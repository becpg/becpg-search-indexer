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

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Periodically calls {@link PauseController#keepAlive()} so that a deliberate pause does not trip the liveness probe.
 */
public class PausedLivenessKeeper {

    private static final Logger LOGGER = LoggerFactory.getLogger(PausedLivenessKeeper.class);
    private static final String THREAD_NAME = "becpg-pause-heartbeat";

    private final PauseController pauseController;
    private final Duration interval;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, THREAD_NAME);
        thread.setDaemon(true);
        return thread;
    });

    /**
     * Creates the keeper.
     *
     * @param pauseController the pause control
     * @param interval the heartbeat period, shorter than the upstream stuck threshold
     */
    public PausedLivenessKeeper(PauseController pauseController, Duration interval) {
        this.pauseController = pauseController;
        this.interval = interval;
    }

    /**
     * Starts the heartbeat.
     */
    public void start() {
        scheduler.scheduleWithFixedDelay(this::beat, interval.toMillis(), interval.toMillis(), TimeUnit.MILLISECONDS);
    }

    /**
     * Stops the heartbeat.
     */
    public void shutdown() {
        scheduler.shutdownNow();
    }

    private void beat() {
        try {
            pauseController.keepAlive();
        } catch (RuntimeException e) {
            LOGGER.warn("Pause heartbeat failed: {}", e.getMessage(), e);
        }
    }
}
