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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

import org.alfresco.indexing.shared.opensearch.ElasticsearchContentModifyPort;
import org.alfresco.reindexing.writers.BulkItemFailureListener;
import org.alfresco.reindexing.writers.MergedBulkItemFailureListener;
import org.alfresco.reindexing.writers.PathBulkItemFailureListener;

/**
 * Decorates the upstream per node failure listeners (dead-letter queue) and the content port, so that the {@link WriteOutcomeTracker} learns which nodes of a chunk were not fully written.
 * <p>
 * The decorators keep the upstream interfaces, which is how the upstream writers look these beans up ({@code ObjectProvider} by interface type). Without dead-letter queue the writers have no failure listener at all and only log refused items; the node is then remembered as written, as it would be lost by the upstream indexer once out of the overlap.
 */
public class WriteOutcomePostProcessor implements BeanPostProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(WriteOutcomePostProcessor.class);

    private final ObjectProvider<WriteOutcomeTracker> outcomes;

    /**
     * @param outcomes the per node outcomes, resolved when the first decorated bean is created
     */
    public WriteOutcomePostProcessor(ObjectProvider<WriteOutcomeTracker> outcomes) {
        this.outcomes = outcomes;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (bean instanceof TrackingContentModifyPort) {
            return bean;
        }
        if (bean instanceof ElasticsearchContentModifyPort port) {
            LOGGER.info("Write deduplication: tracking the content updates of {}", beanName);
            return new TrackingContentModifyPort(port, outcomes.getObject());
        }
        if (bean instanceof BulkItemFailureListener listener) {
            return trackMetadataFailures(listener, beanName);
        }
        if (bean instanceof PathBulkItemFailureListener listener) {
            return trackPathFailures(listener, beanName);
        }
        if (bean instanceof MergedBulkItemFailureListener listener) {
            return trackMergedFailures(listener, beanName);
        }
        return bean;
    }

    private BulkItemFailureListener trackMetadataFailures(BulkItemFailureListener delegate, String beanName) {
        LOGGER.info("Write deduplication: tracking the metadata failures reported to {}", beanName);
        WriteOutcomeTracker tracker = outcomes.getObject();
        return (dbId, nodeRef, commitTimeMs, errorType, errorReason) -> {
            tracker.recordFailure(dbId, nodeRef);
            delegate.onBulkItemFailure(dbId, nodeRef, commitTimeMs, errorType, errorReason);
        };
    }

    private PathBulkItemFailureListener trackPathFailures(PathBulkItemFailureListener delegate, String beanName) {
        LOGGER.info("Write deduplication: tracking the path failures reported to {}", beanName);
        WriteOutcomeTracker tracker = outcomes.getObject();
        return (dbId, nodeRef, commitTimeMs, errorType, errorReason) -> {
            tracker.recordFailure(dbId, nodeRef);
            delegate.onPathBulkItemFailure(dbId, nodeRef, commitTimeMs, errorType, errorReason);
        };
    }

    private MergedBulkItemFailureListener trackMergedFailures(MergedBulkItemFailureListener delegate,
            String beanName) {
        LOGGER.info("Write deduplication: tracking the merged write failures reported to {}", beanName);
        WriteOutcomeTracker tracker = outcomes.getObject();
        return (dbId, nodeRef, commitTimeMs, errorType, errorReason) -> {
            tracker.recordFailure(dbId, nodeRef);
            delegate.onMergedBulkItemFailure(dbId, nodeRef, commitTimeMs, errorType, errorReason);
        };
    }
}
