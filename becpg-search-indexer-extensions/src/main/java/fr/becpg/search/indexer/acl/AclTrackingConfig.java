/*-
 * #%L
 * beCPG Search Indexer :: Extensions
 * %%
 * Copyright (C) 2026 Alfresco Software Limited
 * %%
 * This file is part of the Alfresco software.
 * If the software was purchased under a paid Alfresco license, the terms of
 * the paid license agreement will prevail.  Otherwise, the software is
 * provided under the following open source license terms:
 * 
 * Alfresco is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * Alfresco is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public License
 * along with Alfresco. If not, see <http://www.gnu.org/licenses/>.
 * #L%
 */
package fr.becpg.search.indexer.acl;

import java.time.Clock;
import java.util.Set;

import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.RunIdIncrementer;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.listener.SkipListener;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.ChunkOrientedStepBuilder;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.batch.infrastructure.item.ItemReader;
import org.springframework.batch.infrastructure.item.ItemStreamReader;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.util.backoff.ExponentialBackOff;

import org.alfresco.database.connector.AlfrescoMetadataRepository;
import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.indexing.shared.ElasticsearchProperties;
import org.alfresco.metrics.ReindexingMetrics;
import org.alfresco.reindexing.config.ReindexingCoreProperties;
import org.alfresco.reindexing.model.ReindexingEvent;
import org.alfresco.reindexing.opensearch.ElasticSearchUpdateOperations;
import org.alfresco.reindexing.writers.BulkItemFailureListener;
import org.alfresco.reindexing.writers.ElasticsearchRepoEventItemWriter;

import fr.becpg.search.indexer.acl.AclChangedNodeIdCursor.CursorPageSizes;
import fr.becpg.search.indexer.assoc.AssociationEnricher;
import fr.becpg.search.indexer.assoc.AssociationEnrichingItemWriter;
import fr.becpg.search.indexer.assoc.StaleAssociationCleaner;

/**
 * Wiring of the ACL change tracker: the {@code becpgAclReindex} job (one chunk step reusing the
 * upstream {@code processors} chain and metadata writer) and the polling service.
 * <p>
 * Only the metadata writer is used: an ACL change does not change content or paths, and the metadata
 * write is a scripted upsert of the node fields ({@code READER} / {@code DENIED} included) that leaves
 * the content and path fields in place. Re-extracting content for every node under a re-permissioned
 * root folder would cost one text extraction per node for nothing.
 * <p>
 * No bean of type {@code ItemWriter}, {@code ItemProcessor} or {@code BulkItemFailureListener} is
 * registered, so the upstream by-type injections are left untouched.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = AclTrackingProperties.PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AclTrackingProperties.class)
public class AclTrackingConfig {

    /** Name of the reindex job. */
    public static final String JOB_NAME = "becpgAclReindex";
    /** Name of the reindex step. */
    public static final String STEP_NAME = "becpgAclReindexStep";

    private static final String JOB_BEAN = "becpgAclReindexJob";
    private static final String READER_BEAN = "becpgAclReindexItemReader";
    private static final String UPSTREAM_PROCESSORS_BEAN = "processors";
    private static final String UPSTREAM_TASK_EXECUTOR_BEAN = "reindexTaskExecutor";
    private static final String UPSTREAM_STATE_INDEX_PROPERTY = "alfresco.reindex.continuous.watermarkIndexName";
    private static final String UPSTREAM_STATE_INDEX_DEFAULT = "alfresco-reindex-state";

    /**
     * @param jdbcTemplate template on the Alfresco database, the one the upstream connector uses
     * @return read-only access to the ACL tables
     */
    @Bean
    public AclChangeRepository becpgAclChangeRepository(JdbcTemplate jdbcTemplate) {
        return new AclChangeRepository(jdbcTemplate);
    }

    /**
     * @return the run state shared by the service and the step-scoped reader
     */
    @Bean
    public AclTrackingRunContext becpgAclTrackingRunContext() {
        return new AclTrackingRunContext();
    }

    /**
     * @return write failure counter of the tracker
     */
    @Bean
    public AclWriteFailureCounter becpgAclWriteFailureCounter() {
        return new AclWriteFailureCounter();
    }

    /**
     * The watermark document lives next to the upstream watermark, under an id derived from the indexed
     * index, so several instances indexed against one cluster never share it.
     *
     * @param client search engine client
     * @param properties tracker settings
     * @param elasticsearchProperties upstream index settings
     * @param upstreamStateIndex upstream watermark index
     * @return the watermark store
     */
    @Bean
    public AclWatermarkStore becpgAclWatermarkStore(OpenSearchClient client, AclTrackingProperties properties,
            ElasticsearchProperties elasticsearchProperties,
            @Value("${" + UPSTREAM_STATE_INDEX_PROPERTY + ":" + UPSTREAM_STATE_INDEX_DEFAULT + "}") String upstreamStateIndex) {
        return new OpenSearchAclWatermarkStore(client, properties.resolveStateIndexName(upstreamStateIndex),
                properties.resolveWatermarkDocumentId(elasticsearchProperties.getIndexName()));
    }

    /**
     * Reader of one run, bound to the window passed as job parameters.
     *
     * @param metadataRepository upstream connector
     * @param repository ACL tables access
     * @param runContext run state shared with the service
     * @param properties tracker settings
     * @param window the window job parameters
     * @return the reader
     */
    @Bean(name = READER_BEAN)
    @StepScope
    public ItemStreamReader<AlfrescoNode> becpgAclReindexItemReader(AlfrescoMetadataRepository metadataRepository,
            AclChangeRepository repository, AclTrackingRunContext runContext, AclTrackingProperties properties,
            @Value("#{jobParameters['" + AclReindexJobLauncher.FROM_TIME_PARAMETER + "']}") Long fromEpochMs,
            @Value("#{jobParameters['" + AclReindexJobLauncher.TO_TIME_PARAMETER + "']}") Long toEpochMs) {
        AclChangeWindow window = new AclChangeWindow(fromEpochMs, toEpochMs);
        Set<Long> excluded = runContext.getExcludedChangeSetIds();
        AclChangeSetCursor changeSets = new AclChangeSetCursor(repository, window, excluded, properties.getChangeSetPageSize(),
                runContext::recordVisited);
        AclChangedNodeIdCursor cursor = new AclChangedNodeIdCursor(repository, changeSets, repository.findIndexedStoreIds(),
                new CursorPageSizes(properties.getPageSize(), properties.getAclPageSize()));
        AclChangedNodeItemReader reader = new AclChangedNodeItemReader(metadataRepository, cursor);
        reader.setPageSize(properties.getPageSize());
        return reader;
    }

    /**
     * The chunk step: affected nodes, upstream processors, metadata writer.
     *
     * @param jobRepository Spring Batch repository
     * @param reader the step-scoped reader
     * @param processors the upstream processor chain
     * @param writerFactory builds the metadata writer
     * @param stepSettings retry, skip and threading collaborators
     * @return the step
     */
    @Bean(name = STEP_NAME)
    public Step becpgAclReindexStep(JobRepository jobRepository, @Qualifier(READER_BEAN) ItemReader<AlfrescoNode> reader,
            @Qualifier(UPSTREAM_PROCESSORS_BEAN) ItemProcessor<AlfrescoNode, ReindexingEvent> processors,
            AclMetadataWriterFactory writerFactory, AclStepSettings stepSettings) {
        ChunkOrientedStepBuilder<AlfrescoNode, ReindexingEvent> builder = new ChunkOrientedStepBuilder<AlfrescoNode, ReindexingEvent>(
                STEP_NAME, jobRepository, stepSettings.trackingProperties().getChunkSize())
                .reader(reader)
                .processor(processors)
                .writer(writerFactory.create());
        stepSettings.apply(builder);
        return builder.build();
    }

    /**
     * @param jobRepository Spring Batch repository
     * @param step the reindex step
     * @return the job
     */
    @Bean(name = JOB_BEAN)
    public Job becpgAclReindexJob(JobRepository jobRepository, @Qualifier(STEP_NAME) Step step) {
        return new JobBuilder(JOB_NAME, jobRepository)
                .incrementer(new RunIdIncrementer())
                .start(step)
                .build();
    }

    /**
     * Builds the metadata writer of the ACL step. When association indexing is enabled, the writer is
     * wrapped like the upstream {@code writer} bean: the metadata upsert assigns {@code PROPERTIES} from
     * the event, so an event without its association values would drop their names from
     * {@code PROPERTIES} and break {@code EXISTS} queries and the stale association detection.
     *
     * @param updateOperations upstream bulk request builder
     * @param coreProperties upstream reindex settings
     * @param deadLetterListener upstream dead-letter listener, when enabled
     * @param failureCounter tracker failure counter
     * @param associationEnricher association enricher, when association indexing is enabled
     * @param staleAssociationCleaner stale association remover, when association indexing is enabled
     * @return the writer factory
     */
    @Bean
    public AclMetadataWriterFactory becpgAclMetadataWriterFactory(ElasticSearchUpdateOperations updateOperations,
            ReindexingCoreProperties coreProperties, ObjectProvider<BulkItemFailureListener> deadLetterListener,
            AclWriteFailureCounter failureCounter, ObjectProvider<AssociationEnricher> associationEnricher,
            ObjectProvider<StaleAssociationCleaner> staleAssociationCleaner) {
        return () -> withAssociations(new ElasticsearchRepoEventItemWriter(updateOperations, coreProperties, null,
                failureCounter.listenerDelegatingTo(deadLetterListener.getIfAvailable())), associationEnricher,
                staleAssociationCleaner);
    }

    private static ItemWriter<ReindexingEvent> withAssociations(ItemWriter<ReindexingEvent> metadataWriter,
            ObjectProvider<AssociationEnricher> associationEnricher, ObjectProvider<StaleAssociationCleaner> staleAssociationCleaner) {
        AssociationEnricher enricher = associationEnricher.getIfAvailable();
        StaleAssociationCleaner cleaner = staleAssociationCleaner.getIfAvailable();
        if (enricher == null || cleaner == null) {
            return metadataWriter;
        }
        return new AssociationEnrichingItemWriter(metadataWriter, enricher, cleaner);
    }

    /**
     * @param trackingProperties tracker settings
     * @param coreProperties upstream reindex settings
     * @param backOff upstream retry back-off
     * @param metrics upstream metrics
     * @param skipListeners upstream skip listeners (dead-letter queue)
     * @param taskExecutor upstream task executor, used only when the tracker is multithreaded
     * @return the step settings
     */
    @Bean
    public AclStepSettings becpgAclStepSettings(AclTrackingProperties trackingProperties, ReindexingCoreProperties coreProperties,
            ExponentialBackOff backOff, ReindexingMetrics metrics, ObjectProvider<SkipListener<?, ?>> skipListeners,
            @Qualifier(UPSTREAM_TASK_EXECUTOR_BEAN) ObjectProvider<ThreadPoolTaskExecutor> taskExecutor) {
        return new AclStepSettings(trackingProperties, coreProperties, backOff, metrics, skipListeners, taskExecutor);
    }

    /**
     * @param jobLauncher Spring Batch launcher
     * @param job the reindex job
     * @return the launcher of the reindex job
     */
    @Bean
    public AclReindexJobLauncher becpgAclReindexJobLauncher(JobLauncher jobLauncher, @Qualifier(JOB_BEAN) Job job) {
        return new AclReindexJobLauncher(jobLauncher, job);
    }

    /**
     * The polling service, only in continuous mode (no one-shot {@code alfresco.reindex.jobName}), like
     * the upstream {@code ContinuousReindexingService}.
     *
     * @param jobLauncher launcher of the reindex job
     * @param watermarkStore watermark store
     * @param runContext run state shared with the reader
     * @param failureCounter write failure counter
     * @param properties tracker settings
     * @return the service
     */
    @Bean(destroyMethod = "destroy")
    @ConditionalOnExpression("'${alfresco.reindex.jobName:}'.isEmpty()")
    public AclChangeTrackingService becpgAclChangeTrackingService(AclReindexJobLauncher jobLauncher, AclWatermarkStore watermarkStore,
            AclTrackingRunContext runContext, AclWriteFailureCounter failureCounter, AclTrackingProperties properties) {
        AclTrackingCollaborators collaborators = new AclTrackingCollaborators(jobLauncher, watermarkStore,
                new AclWindowPlanner(properties.getOverlap(), properties.getMaxWindow(), properties.getInitialLookback()),
                new AclWatermarkFactory(properties.getOverlap(), properties.getMaxRememberedChangeSets()), runContext, failureCounter);
        return new AclChangeTrackingService(collaborators, properties, Clock.systemUTC());
    }
}
