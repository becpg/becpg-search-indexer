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
package fr.becpg.search.indexer.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.launch.JobLauncher;

import fr.becpg.search.indexer.admin.PauseController.PauseReason;

class AdminJobRunnerTest {

    private static final String JOB_BEAN = "reindexDlqJob";

    private final UpstreamIndexerBridge upstream = mock(UpstreamIndexerBridge.class);
    private final PauseController pauseController = mock(PauseController.class);
    private final UpstreamQuiescence quiescence = mock(UpstreamQuiescence.class);
    private final Job job = mock(Job.class);
    private final JobLauncher launcher = mock(JobLauncher.class);
    private AdminJobRunner runner;

    @BeforeEach
    void setUp() {
        runner = new AdminJobRunner(upstream, pauseController, quiescence, new MutableClock(1_000L));
        when(upstream.job(JOB_BEAN)).thenReturn(Optional.of(job));
        when(upstream.jobLauncher()).thenReturn(Optional.of(launcher));
        when(pauseController.hasScheduler()).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        runner.shutdown();
    }

    @Test
    void pausesWaitsRunsAndResumes() throws Exception {
        JobExecution execution = execution(BatchStatus.COMPLETED);
        when(launcher.run(any(), any())).thenReturn(execution);
        runner.submit(request());
        waitForEnd();

        InOrder order = inOrder(pauseController, quiescence, launcher);
        order.verify(pauseController).pause(PauseReason.ADMIN_JOB);
        order.verify(quiescence).awaitQuiet();
        order.verify(launcher).run(any(), any());
        order.verify(pauseController).resume(PauseReason.ADMIN_JOB);
        assertEquals(AdminJobState.COMPLETED, runner.currentJob().orElseThrow().status());
    }

    @Test
    void notifiesTheMonitorLikeAContinuousCycle() throws Exception {
        JobExecution execution = execution(BatchStatus.COMPLETED);
        when(launcher.run(any(), any())).thenReturn(execution);
        runner.submit(request());
        waitForEnd();

        InOrder order = inOrder(upstream, launcher);
        order.verify(upstream).notifyMonitorJobStart();
        order.verify(launcher).run(any(), any());
        order.verify(upstream).notifyMonitorJobSuccess();
        order.verify(upstream).notifyMonitorJobEnd();
    }

    @Test
    void failedJobIsNotReportedAsSuccessToTheMonitor() throws Exception {
        JobExecution execution = execution(BatchStatus.FAILED);
        when(launcher.run(any(), any())).thenReturn(execution);
        runner.submit(request());
        waitForEnd();

        verify(upstream, never()).notifyMonitorJobSuccess();
        verify(upstream).notifyMonitorJobEnd();
    }

    @Test
    void recordsFailureAndStillResumes() throws Exception {
        when(launcher.run(any(), any())).thenThrow(new IllegalStateException("boom"));
        runner.submit(request());
        waitForEnd();

        AdminJobState state = runner.currentJob().orElseThrow();
        assertEquals(AdminJobState.FAILED, state.status());
        assertEquals("boom", state.message());
        verify(pauseController).resume(PauseReason.ADMIN_JOB);
    }

    @Test
    void doesNotPauseInOneShotMode() throws Exception {
        when(pauseController.hasScheduler()).thenReturn(false);
        JobExecution execution = execution(BatchStatus.FAILED);
        when(launcher.run(any(), any())).thenReturn(execution);
        runner.submit(request());
        waitForEnd();

        verify(pauseController, never()).pause(any());
        assertEquals(AdminJobState.FAILED, runner.currentJob().orElseThrow().status());
    }

    @Test
    void refusesSecondJobWhileRunning() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        JobExecution execution = execution(BatchStatus.COMPLETED);
        when(launcher.run(any(), any())).thenAnswer(invocation -> {
            release.await(5, TimeUnit.SECONDS);
            return execution;
        });
        runner.submit(request());

        assertThrows(AdminJobBusyException.class, () -> runner.submit(request()));
        release.countDown();
    }

    @Test
    void unsupportedWhenJobMissing() {
        when(upstream.job(JOB_BEAN)).thenReturn(Optional.empty());

        assertThrows(UnsupportedActionException.class, () -> runner.submit(request()));
        assertTrue(runner.currentJob().isEmpty());
    }

    private static AdminJobRunner.AdminJobRequest request() {
        return new AdminJobRunner.AdminJobRequest(AdminActionService.REPLAY_DLQ, JOB_BEAN, new JobParameters());
    }

    private static JobExecution execution(BatchStatus status) {
        JobExecution execution = mock(JobExecution.class);
        when(execution.getStatus()).thenReturn(status);
        when(execution.getAllFailureExceptions()).thenReturn(List.of());
        return execution;
    }

    private void waitForEnd() throws InterruptedException {
        long deadline = System.currentTimeMillis() + 2_000L;
        while (runner.currentJob().map(AdminJobState::isRunning).orElse(true) && System.currentTimeMillis() < deadline) {
            Thread.sleep(10L);
        }
    }
}
