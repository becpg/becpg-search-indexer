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

import java.util.Objects;

import org.springframework.batch.core.scope.context.StepContext;
import org.springframework.batch.core.scope.context.StepSynchronizationManager;

/**
 * {@link DeduplicationScope} read from the Spring Batch step context of the current thread.
 * <p>
 * Spring Batch registers the step context on the step thread and, for a multi-threaded step, around each item processed on a worker thread, so both the processors and the write listeners see it. Only the time window step ({@code reindexByDateStep}) is deduplicated: the ACL step rewrites nodes whose transaction did not change and must always write them, and the other steps (by id, dead letters) are explicit operator requests.
 */
public class StepDeduplicationScope implements DeduplicationScope {

    /** Name of the upstream time window step, mirrored from {@code ElasticsearchReindexByDateJobConfig}. */
    public static final String TIME_WINDOW_STEP_NAME = "reindexByDateStep";

    private static final String FORCED = Boolean.TRUE.toString();

    @Override
    public boolean isRecording() {
        StepContext context = StepSynchronizationManager.getContext();
        return context != null && TIME_WINDOW_STEP_NAME.equals(context.getStepName());
    }

    @Override
    public boolean isDeduplicating() {
        StepContext context = StepSynchronizationManager.getContext();
        return context != null && TIME_WINDOW_STEP_NAME.equals(context.getStepName()) && !isForced(context);
    }

    private static boolean isForced(StepContext context) {
        Object force = context.getJobParameters().get(FORCE_REWRITE_PARAMETER);
        return force != null && Objects.equals(FORCED, force.toString());
    }
}
