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
package fr.becpg.search.indexer.filter;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.metrics.MetricsConstants;
import org.alfresco.reindexing.config.PrefixNamespaceConfig;
import org.alfresco.reindexing.config.ReindexingCoreProperties;
import org.alfresco.reindexing.domain.transform.ContentTransformSupportService;
import org.alfresco.reindexing.model.ReindexingEvent;

/**
 * Wiring of the beCPG node filters placed in front of the upstream processor chain: the type exclusion first, then the write deduplication.
 * <p>
 * The write deduplication is switched off with {@code becpg.indexing.dedup.enabled=false}; the type exclusion with empty {@code becpg.indexing.excluded-types} and {@code becpg.indexing.excluded-types-file}.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IndexingFilterProperties.class)
public class IndexingFilterConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(IndexingFilterConfiguration.class);
    private static final String DEDUP_PREFIX = IndexingFilterProperties.PREFIX + ".dedup";
    private static final String ENABLED = "enabled";
    private static final String TRUE = "true";

    /**
     * Static so the post-processor is registered before the other beans are created.
     *
     * @param filters the node filters, resolved lazily
     * @return the post-processor decorating the upstream {@code processors} bean
     */
    @Bean
    public static ProcessorChainPostProcessor becpgProcessorChainPostProcessor(
            ObjectProvider<ProcessorChainPostProcessor.NodeFilters> filters) {
        return new ProcessorChainPostProcessor(filters);
    }

    /**
     * @param typeExclusionFilter the type exclusion
     * @param duplicateWriteFilter the write deduplication, absent when disabled
     * @return the node filters, in order
     */
    @Bean
    public ProcessorChainPostProcessor.NodeFilters becpgNodeFilters(TypeExclusionFilter typeExclusionFilter,
            ObjectProvider<DuplicateWriteFilter> duplicateWriteFilter) {
        List<ItemProcessor<AlfrescoNode, AlfrescoNode>> filters = new ArrayList<>();
        filters.add(typeExclusionFilter);
        duplicateWriteFilter.ifAvailable(filters::add);
        return new ProcessorChainPostProcessor.NodeFilters(filters);
    }

    /**
     * @param properties the filter settings
     * @return the excluded types, read once at startup
     */
    @Bean
    public ExcludedTypes becpgExcludedTypes(IndexingFilterProperties properties) {
        List<String> generated = new ExcludedTypesFileReader().read(properties.getExcludedTypesFile());
        ExcludedTypes excludedTypes = ExcludedTypes.of(properties.getExcludedTypes(), generated,
                properties.getIncludedTypes());
        LOGGER.info("Node types excluded from the index: {} ({} read from '{}')", excludedTypes.size(),
                generated.size(), properties.getExcludedTypesFile());
        return excludedTypes;
    }

    /**
     * @param becpgExcludedTypes the excluded types
     * @param prefixNamespaceConfig the upstream namespace prefix mapping
     * @return the filter dropping the nodes of an excluded type
     */
    @Bean
    public TypeExclusionFilter becpgTypeExclusionFilter(ExcludedTypes becpgExcludedTypes,
            PrefixNamespaceConfig prefixNamespaceConfig) {
        return new TypeExclusionFilter(becpgExcludedTypes, prefixNamespaceConfig::prefixUriMapper);
    }

    /**
     * Static so the post-processor is registered before the other beans are created.
     *
     * @param outcomes the per node write outcomes, resolved lazily
     * @return the post-processor decorating the failure listeners and the content port
     */
    @Bean
    @ConditionalOnProperty(prefix = DEDUP_PREFIX, name = ENABLED, havingValue = TRUE, matchIfMissing = true)
    public static WriteOutcomePostProcessor becpgWriteOutcomePostProcessor(
            ObjectProvider<WriteOutcomeTracker> outcomes) {
        return new WriteOutcomePostProcessor(outcomes);
    }

    /**
     * @param properties the filter settings
     * @return the nodes already written
     */
    @Bean
    @ConditionalOnProperty(prefix = DEDUP_PREFIX, name = ENABLED, havingValue = TRUE, matchIfMissing = true)
    public WrittenNodeCache becpgWrittenNodeCache(IndexingFilterProperties properties) {
        return new WrittenNodeCache(properties.getDedup().getMaxEntries());
    }

    /**
     * @param properties the filter settings
     * @return the per node write outcomes
     */
    @Bean
    @ConditionalOnProperty(prefix = DEDUP_PREFIX, name = ENABLED, havingValue = TRUE, matchIfMissing = true)
    public WriteOutcomeTracker becpgWriteOutcomeTracker(IndexingFilterProperties properties) {
        return new WriteOutcomeTracker(properties.getDedup().getMaxEntries());
    }

    /**
     * @return the scope read from the running step
     */
    @Bean
    @ConditionalOnProperty(prefix = DEDUP_PREFIX, name = ENABLED, havingValue = TRUE, matchIfMissing = true)
    public DeduplicationScope becpgDeduplicationScope() {
        return new StepDeduplicationScope();
    }

    /**
     * @param becpgWrittenNodeCache the nodes already written
     * @param becpgDeduplicationScope the scope read from the running step
     * @return the filter dropping the nodes already written
     */
    @Bean
    @ConditionalOnProperty(prefix = DEDUP_PREFIX, name = ENABLED, havingValue = TRUE, matchIfMissing = true)
    public DuplicateWriteFilter becpgDuplicateWriteFilter(WrittenNodeCache becpgWrittenNodeCache,
            DeduplicationScope becpgDeduplicationScope) {
        return new DuplicateWriteFilter(becpgWrittenNodeCache, becpgDeduplicationScope);
    }

    /**
     * @param becpgWrittenNodeCache the nodes already written
     * @param overlap the overlap of consecutive continuous windows
     * @return the guard clearing the cache when a window is rewound
     */
    @Bean
    @ConditionalOnProperty(prefix = DEDUP_PREFIX, name = ENABLED, havingValue = TRUE, matchIfMissing = true)
    public WindowRewindGuard becpgWindowRewindGuard(WrittenNodeCache becpgWrittenNodeCache,
            @Value("${alfresco.reindex.continuous.overlap:10m}") Duration overlap) {
        return new WindowRewindGuard(becpgWrittenNodeCache, overlap);
    }

    /**
     * @param becpgWrittenNodeCache the nodes already written
     * @param becpgWriteOutcomeTracker the per node write outcomes
     * @param becpgDeduplicationScope the scope read from the running step
     * @param contentSupport the upstream rule telling which events have a content to transform
     * @param coreProperties the upstream reindexing settings, telling whether the content writer runs
     * @param becpgWindowRewindGuard the guard clearing the cache when a window is rewound
     * @return the write listener filling the cache
     */
    @Bean
    @ConditionalOnProperty(prefix = DEDUP_PREFIX, name = ENABLED, havingValue = TRUE, matchIfMissing = true)
    public WrittenNodeRecorder becpgWrittenNodeRecorder(WrittenNodeCache becpgWrittenNodeCache,
            WriteOutcomeTracker becpgWriteOutcomeTracker, DeduplicationScope becpgDeduplicationScope,
            ObjectProvider<ContentTransformSupportService> contentSupport,
            ObjectProvider<ReindexingCoreProperties> coreProperties, WindowRewindGuard becpgWindowRewindGuard) {
        return new WrittenNodeRecorder(becpgWrittenNodeCache, becpgWriteOutcomeTracker, becpgDeduplicationScope,
                contentExpectation(contentSupport.getIfAvailable(), coreProperties.getIfAvailable()),
                becpgWindowRewindGuard);
    }

    private static Predicate<ReindexingEvent> contentExpectation(ContentTransformSupportService contentSupport,
            ReindexingCoreProperties coreProperties) {
        if (contentSupport == null || coreProperties == null
                || !coreProperties.getEnabledWriterKeys().contains(MetricsConstants.CONTENT)) {
            return event -> false;
        }
        return contentSupport::isContentTransformSupported;
    }
}
