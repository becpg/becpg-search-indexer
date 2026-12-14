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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.step.StepExecution;

class AclReindexJobLauncherTest {

    private JobLauncher jobLauncher;
    private Job job;
    private AclReindexJobLauncher launcher;

    @BeforeEach
    void setUp() {
        jobLauncher = mock(JobLauncher.class);
        job = mock(Job.class);
        launcher = new AclReindexJobLauncher(jobLauncher, job);
    }

    @Test
    void passesTheWindowAsJobParameters() throws Exception {
        JobExecution execution = execution(BatchStatus.COMPLETED, List.of());
        when(jobLauncher.run(eq(job), any(JobParameters.class))).thenReturn(execution);

        launcher.launch(new AclChangeWindow(1000L, 2000L));

        ArgumentCaptor<JobParameters> captor = ArgumentCaptor.forClass(JobParameters.class);
        verify(jobLauncher).run(eq(job), captor.capture());
        assertEquals(1000L, captor.getValue().getLong(AclReindexJobLauncher.FROM_TIME_PARAMETER));
        assertEquals(2000L, captor.getValue().getLong(AclReindexJobLauncher.TO_TIME_PARAMETER));
    }

    @Test
    void summarizesTheStepCounts() throws Exception {
        StepExecution step = mock(StepExecution.class);
        when(step.getReadCount()).thenReturn(10L);
        when(step.getWriteCount()).thenReturn(9L);
        when(step.getSkipCount()).thenReturn(1L);
        JobExecution execution = execution(BatchStatus.COMPLETED, List.of(step));
        when(jobLauncher.run(eq(job), any(JobParameters.class))).thenReturn(execution);

        AclReindexRunResult result = launcher.launch(new AclChangeWindow(1000L, 2000L));

        assertFalse(result.completed(), "a skipped node leaves permissions behind: the window is not processed");
        assertEquals(10L, result.readCount());
        assertEquals(9L, result.writeCount());
        assertEquals(1L, result.skipCount());
        assertEquals("", result.failureSummary());
    }

    @Test
    void failedRunCarriesTheFailureMessages() {
        JobExecution execution = execution(BatchStatus.FAILED, List.of());
        when(execution.getAllFailureExceptions()).thenReturn(List.of(new IllegalStateException("db down")));

        AclReindexRunResult result = AclReindexJobLauncher.summarize(execution);

        assertFalse(result.completed());
        assertEquals("db down", result.failureSummary());
    }

    @Test
    void launchFailureIsWrapped() throws Exception {
        when(jobLauncher.run(eq(job), any(JobParameters.class))).thenThrow(new IllegalStateException("repository down"));

        assertThrows(AclTrackingException.class, () -> launcher.launch(new AclChangeWindow(1000L, 2000L)));
    }

    private static JobExecution execution(BatchStatus status, List<StepExecution> steps) {
        JobExecution execution = mock(JobExecution.class);
        when(execution.getStatus()).thenReturn(status);
        when(execution.getStepExecutions()).thenReturn(steps);
        when(execution.getAllFailureExceptions()).thenReturn(List.of());
        return execution;
    }
}
