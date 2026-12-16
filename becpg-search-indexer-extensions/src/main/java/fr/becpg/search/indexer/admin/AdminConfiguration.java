/*-
 * #%L
 * beCPG Search Indexer :: Extensions
 * %%
 * Copyright (C) 2026 beCPG
 * %%
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Lesser Public License for more details.
 * 
 * You should have received a copy of the GNU General Lesser Public
 * License along with this program.  If not, see
 * <http://www.gnu.org/licenses/lgpl-3.0.html>.
 * #L%
 */
package fr.becpg.search.indexer.admin;

import java.time.Clock;

import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import fr.becpg.search.indexer.acl.AclChangeTrackingService;
import fr.becpg.search.indexer.closure.ClosureBacklogDrainer;
import fr.becpg.search.indexer.embedding.EmbeddingBackfill;
import fr.becpg.search.indexer.embedding.EmbeddingWorker;

/**
 * Wires the beCPG admin services of one indexed instance (status, await, poke, actions). Switched off with {@code becpg.admin.enabled=false}. The HTTP side lives in {@link AdminWebConfiguration} and {@link AdminApiController}.
 * <p>
 * The beans are declared here rather than annotated, so that the whole feature follows this single condition; only {@link AdminApiController} is component-scanned, and it carries the same condition.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = AdminProperties.PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AdminProperties.class)
public class AdminConfiguration {

    /** Not exposed as a bean, so that it can never clash with a clock defined by another extension. */
    private static final Clock CLOCK = Clock.systemUTC();

    /**
     * Declares the {@link IndexNames} of the admin feature.
     *
     * @return the bean
     */
    @Bean
    public IndexNames becpgAdminIndexNames(@Value("${elasticsearch.indexName:alfresco}") String contentIndex,
            @Value("${alfresco.reindex.continuous.watermarkIndexName:alfresco-reindex-state}") String stateIndex,
            @Value("${alfresco.reindex.dead-letter.indexName:alfresco-reindex-dead-letter}") String deadLetterIndex) {
        return new IndexNames(contentIndex, stateIndex, deadLetterIndex);
    }

    /**
     * Declares the {@link UpstreamIndexerBridge} of the admin feature.
     *
     * @return the bean
     */
    @Bean
    public UpstreamIndexerBridge becpgUpstreamIndexerBridge(ListableBeanFactory beanFactory) {
        return new UpstreamIndexerBridge(beanFactory);
    }

    /**
     * Declares the {@link WatermarkReader} of the admin feature.
     *
     * @return the bean
     */
    @Bean
    public WatermarkReader becpgWatermarkReader(OpenSearchClient openSearchClient, IndexNames becpgAdminIndexNames) {
        return new WatermarkReader(openSearchClient, becpgAdminIndexNames.stateIndex());
    }

    /**
     * Declares the {@link SearchEngineProbe} of the admin feature.
     *
     * @return the bean
     */
    @Bean
    public SearchEngineProbe becpgSearchEngineProbe(OpenSearchClient openSearchClient) {
        return new SearchEngineProbe(openSearchClient);
    }

    /**
     * Declares the {@link RepositoryDatabaseProbe} of the admin feature.
     *
     * @return the bean
     */
    @Bean
    public RepositoryDatabaseProbe becpgRepositoryDatabaseProbe(JdbcTemplate jdbcTemplate) {
        return new RepositoryDatabaseProbe(jdbcTemplate);
    }

    /**
     * Declares the {@link PauseController} of the admin feature.
     *
     * @return the bean
     */
    @Bean
    public PauseController becpgPauseController(UpstreamIndexerBridge becpgUpstreamIndexerBridge) {
        return new PauseController(becpgUpstreamIndexerBridge);
    }

    /**
     * Declares the {@link UpstreamQuiescence} of the admin feature.
     *
     * @return the bean
     */
    @Bean
    public UpstreamQuiescence becpgUpstreamQuiescence(UpstreamIndexerBridge becpgUpstreamIndexerBridge,
            AdminProperties properties) {
        return new UpstreamQuiescence(becpgUpstreamIndexerBridge::isWindowRunning,
                properties.getActions().getQuietPeriod(), properties.getActions().getQuiesceTimeout(),
                System::currentTimeMillis, Thread::sleep);
    }

    /**
     * Declares the {@link AdminJobRunner} of the admin feature.
     *
     * @return the bean
     */
    @Bean(destroyMethod = "shutdown")
    public AdminJobRunner becpgAdminJobRunner(UpstreamIndexerBridge becpgUpstreamIndexerBridge,
            PauseController becpgPauseController, UpstreamQuiescence becpgUpstreamQuiescence) {
        return new AdminJobRunner(becpgUpstreamIndexerBridge, becpgPauseController, becpgUpstreamQuiescence,
                CLOCK);
    }

    /**
     * Declares the {@link PausedLivenessKeeper} of the admin feature.
     *
     * @return the bean
     */
    @Bean(initMethod = "start", destroyMethod = "shutdown")
    public PausedLivenessKeeper becpgPausedLivenessKeeper(PauseController becpgPauseController,
            AdminProperties properties) {
        return new PausedLivenessKeeper(becpgPauseController, properties.getActions().getPausedHeartbeat());
    }

    /**
     * Declares the {@link AclTrackerView} of the admin feature.
     *
     * @param aclTracker the ACL change tracker, absent when disabled or in one-shot mode
     * @return the bean
     */
    @Bean
    public AclTrackerView becpgAclTrackerView(ObjectProvider<AclChangeTrackingService> aclTracker) {
        return AclTrackerView.of(aclTracker.getIfAvailable());
    }

    /**
     * Declares the {@link EmbeddingBacklogView} of the admin feature.
     *
     * @param embeddingWorker the embedding worker, absent when the entity vectors are disabled
     * @return the bean
     */
    @Bean
    public EmbeddingBacklogView becpgEmbeddingBacklogView(ObjectProvider<EmbeddingWorker> embeddingWorker) {
        return EmbeddingBacklogView.of(embeddingWorker.getIfAvailable());
    }

    /**
     * Declares the {@link ClosureBacklogView} of the admin feature.
     *
     * @param closureBacklogDrainer the closure backlog drainer, absent when the closures are disabled
     * @return the bean
     */
    @Bean
    public ClosureBacklogView becpgClosureBacklogView(ObjectProvider<ClosureBacklogDrainer> closureBacklogDrainer) {
        return ClosureBacklogView.of(closureBacklogDrainer.getIfAvailable());
    }

    /**
     * Declares the {@link StatusService} of the admin feature.
     *
     * @return the bean
     */
    @Bean
    public StatusService becpgStatusService(AdminProperties properties, IndexNames becpgAdminIndexNames,
            StatusSources becpgStatusSources) {
        return new StatusService(properties, becpgAdminIndexNames, becpgStatusSources, CLOCK);
    }

    /**
     * Declares the {@link StatusSources} of the admin feature.
     *
     * @return the bean
     */
    @Bean
    public StatusSources becpgStatusSources(WatermarkReader becpgWatermarkReader,
            SearchEngineProbe becpgSearchEngineProbe, RepositoryDatabaseProbe becpgRepositoryDatabaseProbe,
            UpstreamIndexerBridge becpgUpstreamIndexerBridge, AdminJobRunner becpgAdminJobRunner,
            AclTrackerView becpgAclTrackerView, EmbeddingBacklogView becpgEmbeddingBacklogView,
            ClosureBacklogView becpgClosureBacklogView) {
        return new StatusSources(becpgWatermarkReader, becpgSearchEngineProbe, becpgRepositoryDatabaseProbe,
                becpgUpstreamIndexerBridge, becpgAdminJobRunner, becpgAclTrackerView, becpgEmbeddingBacklogView,
                becpgClosureBacklogView);
    }

    /**
     * Declares the {@link AwaitService} of the admin feature.
     *
     * @return the bean
     */
    @Bean(initMethod = "start", destroyMethod = "shutdown")
    public AwaitService becpgAwaitService(AdminProperties properties, WatermarkReader becpgWatermarkReader,
            SearchEngineProbe becpgSearchEngineProbe, StatusService becpgStatusService,
            IndexNames becpgAdminIndexNames, AclTrackerView becpgAclTrackerView, CycleTrigger becpgCycleTrigger) {
        AwaitSources sources = new AwaitSources(becpgWatermarkReader, becpgSearchEngineProbe, becpgStatusService,
                becpgAdminIndexNames.contentIndex(), becpgAclTrackerView, becpgCycleTrigger);
        return new AwaitService(properties.getAwait(), sources, CLOCK);
    }

    /**
     * Declares the {@link CycleTrigger} of the admin feature, behind {@code POST /becpg/api/v1/poke} and the await.
     *
     * @return the bean
     */
    @Bean
    public CycleTrigger becpgCycleTrigger(UpstreamIndexerBridge becpgUpstreamIndexerBridge) {
        return new CoalescingCycleTrigger(
                () -> becpgUpstreamIndexerBridge.continuousService().flatMap(ReflectiveCycleScheduler::of));
    }

    /**
     * Declares the {@link AdminActionService} of the admin feature.
     *
     * @return the bean
     */
    @Bean
    public AdminActionService becpgAdminActionService(PauseController becpgPauseController,
            AdminJobRunner becpgAdminJobRunner, ObjectProvider<EmbeddingBackfill> embeddingBackfill) {
        return new AdminActionService(becpgPauseController, becpgAdminJobRunner, new AdminAuditLog(),
                CLOCK, EmbeddingBackfillTrigger.of(embeddingBackfill.getIfAvailable()));
    }

    /**
     * Declares the {@link InstanceServices} of this application, the single instance it indexes.
     *
     * @param properties the admin settings, giving the instance id
     * @return the bean
     */
    @Bean
    public InstanceServices becpgInstanceServices(AdminProperties properties, StatusService becpgStatusService,
            AwaitService becpgAwaitService, CycleTrigger becpgCycleTrigger, AdminActionService becpgAdminActionService) {
        return new InstanceServices(properties.getInstanceId(), becpgStatusService, becpgAwaitService, becpgCycleTrigger,
                becpgAdminActionService);
    }

    /**
     * Declares the {@link InstanceDirectory} of the single-instance application: its own admin services.
     *
     * @param becpgInstanceServices the admin services of this application
     * @param becpgAdminIndexNames the index names
     * @param repositoryUrl the repository base URL
     * @return the bean
     */
    @Bean
    public InstanceDirectory becpgInstanceDirectory(InstanceServices becpgInstanceServices, IndexNames becpgAdminIndexNames,
            @Value("${alfresco.repository.url:}") String repositoryUrl) {
        return new SingleInstanceDirectory(becpgInstanceServices, becpgAdminIndexNames.contentIndex(),
                repositoryUrl.isBlank() ? null : repositoryUrl);
    }
}
