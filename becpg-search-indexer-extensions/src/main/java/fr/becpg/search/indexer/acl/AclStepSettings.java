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

import org.springframework.batch.core.listener.SkipListener;
import org.springframework.batch.core.step.builder.ChunkOrientedStepBuilder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.util.backoff.ExponentialBackOff;

import org.alfresco.metrics.ReindexingMetrics;
import org.alfresco.reindexing.config.ReindexingCoreProperties;
import org.alfresco.reindexing.config.utils.StepConfigurer;

/**
 * Applies the upstream retry and skip policy to the ACL reindex step, and the upstream thread pool
 * when {@code becpg.acl-tracking.multithreaded} is set. Single-threaded by default so the tracker does
 * not compete with the main reindex for the shared pool.
 *
 * @param trackingProperties tracker settings
 * @param coreProperties upstream reindex settings
 * @param backOff upstream retry back-off
 * @param metrics upstream metrics
 * @param skipListeners upstream skip listeners
 * @param taskExecutor upstream task executor
 */
public record AclStepSettings(AclTrackingProperties trackingProperties, ReindexingCoreProperties coreProperties,
        ExponentialBackOff backOff, ReindexingMetrics metrics, ObjectProvider<SkipListener<?, ?>> skipListeners,
        ObjectProvider<ThreadPoolTaskExecutor> taskExecutor) {

    /**
     * @param builder the step builder to configure
     */
    public void apply(ChunkOrientedStepBuilder<?, ?> builder) {
        if (trackingProperties.isMultithreaded()) {
            StepConfigurer.withRetrySkipAndMultithreadSettings(builder, AclTrackingConfig.STEP_NAME, coreProperties, backOff,
                    taskExecutor.getObject(), metrics, skipListeners);
        } else {
            StepConfigurer.withRetryAndSkipSettings(builder, AclTrackingConfig.STEP_NAME, coreProperties, backOff, metrics,
                    skipListeners);
        }
    }
}
