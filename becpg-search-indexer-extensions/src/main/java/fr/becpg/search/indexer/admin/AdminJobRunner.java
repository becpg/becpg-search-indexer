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

import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.launch.JobLauncher;

/**
 * Runs one upstream batch job at a time on behalf of an operator action.
 * <p>
 * The job runs on a dedicated thread. Before it starts, the continuous scheduler is paused and the runner waits for its in-flight window to end; the scheduler is released when the job ends, whatever the outcome.
 * <p>
 * The job is wrapped in the same monitor notifications as a continuous cycle ({@code notifyJobStart}, {@code notifyJobSuccess} when it completed, {@code notifyJobEnd}), so the {@code ReindexCycleListener}s behave identically: the renames and category deletes collected during a {@code reindex-from} are swept when it completes, instead of being cleared by the next continuous cycle.
 * <p>
 * The upstream scheduler does not stop between the chunks of a catch-up: after a long outage the quiescence wait covers the whole catch-up, so {@code becpg.admin.actions.quiesce-timeout} must be sized for it.
 */
@SuppressWarnings("removal")
public class AdminJobRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(AdminJobRunner.class);
    private static final String THREAD_NAME = "becpg-admin-job";
    private static final String MISSING_JOB = "Job bean not defined in this application: ";
    private static final String MISSING_LAUNCHER = "No Spring Batch JobLauncher in this application";
    private static final String BUSY = "An admin job is already running: ";
    private static final String QUEUED = "Queued";
    private static final String INTERRUPTED = "Interrupted";
    private static final String FAILURE_SEPARATOR = "; ";
    private static final long SHUTDOWN_WAIT_SECONDS = 30L;

    private final UpstreamIndexerBridge upstream;
    private final PauseController pauseController;
    private final UpstreamQuiescence quiescence;
    private final Clock clock;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, THREAD_NAME);
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicReference<AdminJobState> current = new AtomicReference<>();

    /**
     * Creates the runner.
     *
     * @param upstream the upstream bean lookup
     * @param pauseController the scheduler pause control
     * @param quiescence the wait for the in-flight window
     * @param clock the clock
     */
    public AdminJobRunner(UpstreamIndexerBridge upstream, PauseController pauseController,
            UpstreamQuiescence quiescence, Clock clock) {
        this.upstream = upstream;
        this.pauseController = pauseController;
        this.quiescence = quiescence;
        this.clock = clock;
    }

    /**
     * Submits a job.
     *
     * @param request the action, job bean name and parameters
     * @return the state of the queued job
     * @throws UnsupportedActionException when the job or the launcher is not defined
     * @throws AdminJobBusyException when another admin job is running
     */
    public AdminJobState submit(AdminJobRequest request) {
        Job job = upstream.job(request.jobBean())
                .orElseThrow(() -> new UnsupportedActionException(MISSING_JOB + request.jobBean()));
        JobLauncher launcher = upstream.jobLauncher().orElseThrow(() -> new UnsupportedActionException(MISSING_LAUNCHER));
        AdminJobState queued = reserve(request.action());
        executor.execute(() -> run(job, launcher, request.parameters()));
        return queued;
    }

    /**
     * Returns the running or last finished job.
     *
     * @return the job state, or empty when no job ran since startup
     */
    public Optional<AdminJobState> currentJob() {
        return Optional.ofNullable(current.get());
    }

    /**
     * Stops the job thread; called on context shutdown.
     */
    public void shutdown() {
        executor.shutdownNow();
        try {
            executor.awaitTermination(SHUTDOWN_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized AdminJobState reserve(String action) {
        AdminJobState running = current.get();
        if (running != null && running.isRunning()) {
            throw new AdminJobBusyException(BUSY + running.action());
        }
        AdminJobState queued = new AdminJobState(action, AdminJobState.RUNNING, clock.millis(), null, QUEUED);
        current.set(queued);
        return queued;
    }

    /**
     * Pauses the scheduler, waits for quiescence, runs the job, releases the scheduler and records the outcome.
     *
     * @param job the job
     * @param launcher the launcher
     * @param parameters the job parameters
     */
    private void run(Job job, JobLauncher launcher, JobParameters parameters) {
        boolean paused;
        try {
            paused = pauseForJob();
        } catch (RuntimeException e) {
            LOGGER.error("Cannot pause continuous reindexing for the admin job", e);
            finish(new JobOutcome(AdminJobState.FAILED, e.getMessage()));
            return;
        }
        JobOutcome outcome;
        try {
            outcome = launch(job, launcher, parameters);
        } finally {
            if (paused) {
                releaseScheduler();
            }
        }
        finish(outcome);
    }

    private JobOutcome launch(Job job, JobLauncher launcher, JobParameters parameters) {
        try {
            quiescence.awaitQuiet();
            JobExecution execution = runNotifyingMonitor(job, launcher, parameters);
            boolean completed = execution.getStatus() == BatchStatus.COMPLETED;
            return new JobOutcome(completed ? AdminJobState.COMPLETED : AdminJobState.FAILED, describe(execution));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new JobOutcome(AdminJobState.FAILED, INTERRUPTED);
        } catch (Exception e) {
            LOGGER.error("Admin job {} failed", job.getName(), e);
            return new JobOutcome(AdminJobState.FAILED, e.getMessage());
        }
    }

    private JobExecution runNotifyingMonitor(Job job, JobLauncher launcher, JobParameters parameters) throws Exception {
        upstream.notifyMonitorJobStart();
        try {
            JobExecution execution = launcher.run(job, parameters);
            if (execution.getStatus() == BatchStatus.COMPLETED) {
                upstream.notifyMonitorJobSuccess();
            }
            return execution;
        } finally {
            upstream.notifyMonitorJobEnd();
        }
    }

    private void releaseScheduler() {
        try {
            pauseController.resume(PauseController.PauseReason.ADMIN_JOB);
        } catch (RuntimeException e) {
            LOGGER.error("Cannot resume continuous reindexing after the admin job", e);
        }
    }

    private boolean pauseForJob() {
        if (!pauseController.hasScheduler()) {
            return false;
        }
        pauseController.pause(PauseController.PauseReason.ADMIN_JOB);
        return true;
    }

    private void finish(JobOutcome outcome) {
        AdminJobState finished = current.get().finish(outcome.status(), clock.millis(), outcome.message());
        current.set(finished);
        LOGGER.info("Admin job {} ended: {} ({})", finished.action(), outcome.status(), outcome.message());
    }

    private static String describe(JobExecution execution) {
        StringBuilder description = new StringBuilder(execution.getStatus().toString());
        for (Throwable failure : execution.getAllFailureExceptions()) {
            description.append(FAILURE_SEPARATOR).append(failure.getMessage());
        }
        return description.toString();
    }

    private record JobOutcome(String status, String message) {
    }

    /**
     * A job to run for an operator action.
     *
     * @param action the action name
     * @param jobBean the job bean name
     * @param parameters the job parameters
     */
    public record AdminJobRequest(String action, String jobBean, JobParameters parameters) {
    }
}
