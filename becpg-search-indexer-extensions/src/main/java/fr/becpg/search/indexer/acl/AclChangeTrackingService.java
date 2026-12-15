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
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import fr.becpg.search.indexer.acl.AclWatermarkFactory.AclRunRecord;

/**
 * Polls the ACL change sets with its own watermark and reindexes the nodes whose permissions changed,
 * next to the upstream {@code ContinuousReindexingService} which only sees node transactions.
 * <p>
 * One cycle: read the watermark, plan the window, run {@code becpgAclReindex} on it, store the new
 * watermark. A failed run, a run that skipped items or a run whose writer reported refused documents
 * leaves the anchor in place so the same window is retried with backoff; a backlog is caught up window
 * by window. No error, {@link Error} included, ever escapes the scheduled task: the executor would
 * otherwise cancel every later run silently while the status still reports the tracker running.
 */
public class AclChangeTrackingService implements SmartLifecycle {

    private static final Logger LOGGER = LoggerFactory.getLogger(AclChangeTrackingService.class);
    private static final String THREAD_NAME = "becpg-acl-tracking";
    private static final int MAX_BACKOFF_SHIFT = 20;
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 120;

    private final AclTrackingCollaborators collaborators;
    private final AclTrackingProperties properties;
    private final Clock clock;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, THREAD_NAME);
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicBoolean cycleRequested = new AtomicBoolean();
    private final AtomicInteger consecutiveFailures = new AtomicInteger();
    private volatile Optional<AclWatermark> lastKnownWatermark = Optional.empty();
    private volatile String lastError;
    private volatile long lastCycleEndEpochMs;
    private ScheduledFuture<?> scheduledFuture;

    /**
     * @param collaborators job launcher, store, planner and run context
     * @param properties tracker settings
     * @param clock time source
     */
    public AclChangeTrackingService(AclTrackingCollaborators collaborators, AclTrackingProperties properties, Clock clock) {
        this.collaborators = collaborators;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        LOGGER.info("Starting ACL change tracking (pollingInterval={}, overlap={}, maxWindow={}, pageSize={})",
                properties.getPollingInterval(), properties.getOverlap(), properties.getMaxWindow(), properties.getPageSize());
        schedule(0);
    }

    @Override
    public synchronized void stop() {
        if (running.compareAndSet(true, false) && scheduledFuture != null) {
            scheduledFuture.cancel(false);
            LOGGER.info("ACL change tracking stopped");
        }
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    @Override
    public boolean isAutoStartup() {
        return properties.isAutoStart();
    }

    /**
     * Stops the scheduler thread, waiting for a running cycle to finish.
     */
    public void destroy() {
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * @return a snapshot of the tracker for the status API
     */
    public AclTrackingStatus getStatus() {
        AclWatermark watermark = lastKnownWatermark.orElseGet(AclWatermark::new);
        return new AclTrackingStatus(running.get(), watermark.getLastSuccessfulToTimeEpochMs(),
                watermark.getLastRunFromTimeEpochMs(), watermark.getLastRunToTimeEpochMs(), watermark.getLastRunStatus(),
                watermark.getLastRunReadCount(), watermark.getLastRunWriteCount(), consecutiveFailures.get(), lastError,
                lastCycleEndEpochMs, collaborators.failureCounter().getFailureCount());
    }

    /**
     * Tells the await API whether ACL changes committed before a time are indexed.
     *
     * @param epochMs commit time to wait for
     * @return whether a completed window ends after {@code epochMs}
     */
    public boolean isCaughtUpTo(long epochMs) {
        return AclWatermarkFactory.lastSuccessfulTo(lastKnownWatermark).orElse(0L) > epochMs;
    }

    /**
     * Runs a cycle as soon as the tracker thread is free, without waiting for the polling interval: the await API
     * calls it so that a permission change is indexed within seconds. Requests made while one is already queued are
     * merged into it.
     *
     * @return {@code true} when a cycle was queued, {@code false} when the tracker is stopped or one is already queued
     */
    public boolean requestCycle() {
        if (!running.get() || !cycleRequested.compareAndSet(false, true)) {
            return false;
        }
        try {
            scheduler.execute(this::runRequestedCycles);
            return true;
        } catch (RejectedExecutionException e) {
            cycleRequested.set(false);
            LOGGER.debug("ACL tracking thread refused the requested cycle: {}", e.getMessage());
            return false;
        }
    }

    private void runRequestedCycles() {
        cycleRequested.set(false);
        if (running.get()) {
            runCycles();
        }
    }

    void runCycles() {
        try {
            runUntilCaughtUp();
            onCycleSuccess();
        } catch (AclWatermarkConflictException e) {
            LOGGER.error("ACL watermark conflict: another indexer tracks the same state document. {}", e.getMessage());
            onCycleFailure(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            onCycleFailure(e);
        } catch (RuntimeException e) {
            onCycleFailure(e);
        } catch (Error e) {
            LOGGER.error("ACL change tracking cycle died: {}", e.toString(), e);
            onCycleFailure(e);
        } finally {
            lastCycleEndEpochMs = clock.millis();
        }
    }

    private void runUntilCaughtUp() throws InterruptedException {
        while (runCycle() && running.get()) {
            Thread.sleep(properties.getCatchUpPollingInterval().toMillis());
        }
    }

    /**
     * Processes one window.
     *
     * @return whether more windows are pending immediately
     */
    boolean runCycle() {
        Optional<AclWatermark> previous = collaborators.watermarkStore().read();
        lastKnownWatermark = previous;
        Optional<AclWindowPlan> plan = collaborators.planner().plan(AclWatermarkFactory.lastSuccessfulTo(previous), clock.millis());
        if (plan.isEmpty()) {
            return false;
        }
        AclChangeWindow window = plan.get().window();
        collaborators.runContext().begin(AclWatermarkFactory.processedChangeSetIds(previous));
        long failuresBefore = collaborators.failureCounter().getFailureCount();
        AclReindexRunResult launched = collaborators.jobLauncher().launch(window);
        AclReindexRunResult result = launched.withWriteFailures(collaborators.failureCounter().getFailureCount() - failuresBefore);
        storeWatermark(previous, new AclRunRecord(window, result, collaborators.runContext().getVisitedChangeSets()));
        if (!result.completed()) {
            throw new AclTrackingException("ACL reindex of " + window + " not processed, watermark not advanced: "
                    + result.incompleteReason());
        }
        logRun(window, result);
        return plan.get().catchingUp();
    }

    private void storeWatermark(Optional<AclWatermark> previous, AclRunRecord run) {
        AclWatermark next = collaborators.watermarkFactory().next(previous, run);
        collaborators.watermarkStore().write(next);
        lastKnownWatermark = Optional.of(next);
    }

    private static void logRun(AclChangeWindow window, AclReindexRunResult result) {
        if (result.readCount() > 0) {
            LOGGER.info("ACL changes {} - {}: {} nodes read, {} written, {} skipped", window.fromEpochMs(), window.toEpochMs(),
                    result.readCount(), result.writeCount(), result.skipCount());
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("No node affected by ACL changes {} - {}", window.fromEpochMs(), window.toEpochMs());
        }
    }

    private void onCycleSuccess() {
        lastError = null;
        if (consecutiveFailures.getAndSet(0) > 0) {
            LOGGER.info("ACL change tracking recovered");
        }
    }

    private void onCycleFailure(Throwable e) {
        int failures = consecutiveFailures.incrementAndGet();
        lastError = e.getMessage();
        long backoff = computeBackoff(failures);
        LOGGER.warn("ACL change tracking cycle failed ({} in a row), next attempt in {} ms: {}", failures, backoff, e.getMessage(), e);
        schedule(backoff);
    }

    /**
     * Delay before the next attempt after consecutive failures. It starts from the catch-up interval (1 s by default), not
     * from the polling interval: most failures are transient (HTTP 429 of the OpenSearch circuit breaker during a burst
     * of writes), and the await API waits for this tracker, so a 60 s pause after one refused write held the waiting
     * callers for a minute.
     *
     * @param failures consecutive failures, at least 1
     * @return the delay in milliseconds, at most the maximum polling interval
     */
    long computeBackoff(int failures) {
        long base = properties.getCatchUpPollingInterval().toMillis();
        long backoff = base * (1L << Math.min(failures, MAX_BACKOFF_SHIFT));
        return Math.min(backoff, properties.getMaxPollingInterval().toMillis());
    }

    private synchronized void schedule(long initialDelayMs) {
        if (!running.get()) {
            return;
        }
        if (scheduledFuture != null) {
            scheduledFuture.cancel(false);
        }
        scheduledFuture = scheduler.scheduleWithFixedDelay(this::runCycles, initialDelayMs,
                properties.getPollingInterval().toMillis(), TimeUnit.MILLISECONDS);
    }

    @Override
    public synchronized void stop(Runnable callback) {
        stop();
        callback.run();
    }
}
