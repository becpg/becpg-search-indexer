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

import java.util.EnumSet;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * Stops and restarts the upstream continuous scheduler on behalf of the operator and of admin jobs.
 * <p>
 * The scheduler stays stopped while at least one reason holds it, so an operator pause survives the end of an admin job, and an admin job does not restart a scheduler the operator paused. A scheduler that was already stopped when an admin job started (auto start disabled) is not started at the end of the job; an operator resume always starts it.
 * <p>
 * Stopping the scheduler only cancels its next cycles: a cycle in flight runs to completion (see {@link UpstreamQuiescence}). While paused, {@link #keepAlive()} ticks the monitor heartbeat, otherwise the liveness probe would report the deliberately idle scheduler as stuck after {@code alfresco.reindex.continuous.stuckThreshold}.
 */
public class PauseController {

    private static final Logger LOGGER = LoggerFactory.getLogger(PauseController.class);
    private static final String NO_SCHEDULER = "No continuous reindexing scheduler in this application (one-shot mode)";

    private final UpstreamIndexerBridge upstream;
    private final Set<PauseReason> reasons = EnumSet.noneOf(PauseReason.class);
    private boolean stoppedByUs;

    /**
     * Creates the controller.
     *
     * @param upstream the upstream bean lookup
     */
    public PauseController(UpstreamIndexerBridge upstream) {
        this.upstream = upstream;
    }

    /**
     * Holds the scheduler stopped for a reason, stopping it when it runs.
     *
     * @param reason why the scheduler is paused
     * @throws UnsupportedActionException when there is no scheduler
     */
    public synchronized void pause(PauseReason reason) {
        SmartLifecycle scheduler = scheduler();
        reasons.add(reason);
        if (scheduler.isRunning()) {
            scheduler.stop();
            stoppedByUs = true;
            LOGGER.info("Continuous reindexing paused ({})", reason);
        }
    }

    /**
     * Releases a reason and restarts the scheduler when no reason is left.
     *
     * @param reason the reason to release
     * @throws UnsupportedActionException when there is no scheduler
     */
    public synchronized void resume(PauseReason reason) {
        SmartLifecycle scheduler = scheduler();
        reasons.remove(reason);
        if (!reasons.isEmpty() || scheduler.isRunning()) {
            return;
        }
        if (stoppedByUs || reason == PauseReason.OPERATOR) {
            scheduler.start();
            stoppedByUs = false;
            LOGGER.info("Continuous reindexing resumed ({})", reason);
        }
    }

    /**
     * Tells whether a reason currently holds the scheduler.
     *
     * @param reason the reason
     * @return {@code true} when held
     */
    public synchronized boolean isHeldBy(PauseReason reason) {
        return reasons.contains(reason);
    }

    /**
     * Tells whether there is a scheduler to pause.
     *
     * @return {@code true} in continuous mode
     */
    public boolean hasScheduler() {
        return upstream.continuousService().isPresent();
    }

    /**
     * Ticks the monitor heartbeat while the scheduler is held stopped.
     */
    public void keepAlive() {
        boolean paused;
        synchronized (this) {
            paused = !reasons.isEmpty();
        }
        if (paused) {
            upstream.recordMonitorActivity();
        }
    }

    private SmartLifecycle scheduler() {
        return upstream.continuousService().orElseThrow(() -> new UnsupportedActionException(NO_SCHEDULER));
    }

    /**
     * Why the scheduler is held stopped.
     */
    public enum PauseReason {

        /** An operator ran the pause action. */
        OPERATOR,

        /** An admin job is running. */
        ADMIN_JOB
    }
}
