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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.JobInstance;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.scope.context.StepSynchronizationManager;
import org.springframework.batch.core.step.StepExecution;

class StepDeduplicationScopeTest {

    private static final String ACL_STEP = "becpgAclReindexStep";

    private final StepDeduplicationScope scope = new StepDeduplicationScope();

    @AfterEach
    void tearDown() {
        StepSynchronizationManager.close();
    }

    @Test
    void deduplicatesTheTimeWindowStep() {
        register(StepDeduplicationScope.TIME_WINDOW_STEP_NAME, new JobParameters());

        assertTrue(scope.isRecording());
        assertTrue(scope.isDeduplicating());
    }

    @Test
    void recordsButDoesNotDeduplicateAForcedRun() {
        register(StepDeduplicationScope.TIME_WINDOW_STEP_NAME, new JobParametersBuilder()
                .addString(DeduplicationScope.FORCE_REWRITE_PARAMETER, "true").toJobParameters());

        assertTrue(scope.isRecording());
        assertFalse(scope.isDeduplicating());
    }

    @Test
    void leavesTheAclStepAlone() {
        register(ACL_STEP, new JobParameters());

        assertFalse(scope.isRecording());
        assertFalse(scope.isDeduplicating());
    }

    @Test
    void leavesAThreadWithoutStepAlone() {
        assertFalse(scope.isRecording());
        assertFalse(scope.isDeduplicating());
    }

    private static void register(String stepName, JobParameters parameters) {
        JobExecution jobExecution = new JobExecution(1L, new JobInstance(1L, "job"), parameters);
        StepSynchronizationManager.register(new StepExecution(1L, stepName, jobExecution));
    }
}
