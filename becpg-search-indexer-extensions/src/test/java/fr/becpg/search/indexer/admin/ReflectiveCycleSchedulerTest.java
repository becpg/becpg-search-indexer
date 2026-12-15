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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.SmartLifecycle;

class ReflectiveCycleSchedulerTest {

    private final ContinuousServiceLookalike service = new ContinuousServiceLookalike();

    @AfterEach
    void tearDown() {
        service.scheduler.shutdownNow();
    }

    @Test
    void runsTheCycleOfTheServiceOnItsOwnThread() throws Exception {
        CycleScheduler scheduler = ReflectiveCycleScheduler.of(service).orElseThrow();

        scheduler.submit(scheduler::runCycle);
        service.scheduler.shutdown();
        assertTrue(service.scheduler.awaitTermination(5, TimeUnit.SECONDS));

        assertEquals(1, service.cycles);
        assertEquals(ContinuousServiceLookalike.THREAD_NAME, service.cycleThread);
    }

    @Test
    void followsTheLifecycleOfTheService() {
        CycleScheduler scheduler = ReflectiveCycleScheduler.of(service).orElseThrow();

        service.running = false;

        assertFalse(scheduler.isActive());
    }

    @Test
    void isAbsentWhenTheServiceHasNoSuchMembers() {
        Optional<CycleScheduler> scheduler = ReflectiveCycleScheduler.of(new PlainLifecycle());

        assertTrue(scheduler.isEmpty());
    }

    /**
     * Mirrors the members of the upstream {@code ContinuousReindexingService} that the scheduler relies on.
     */
    private static class ContinuousServiceLookalike extends PlainLifecycle {

        private static final String THREAD_NAME = "continuous-reindex";

        private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
                runnable -> new Thread(runnable, THREAD_NAME));
        private volatile int cycles;
        private volatile String cycleThread;

        void runCycleSafe() {
            cycles++;
            cycleThread = Thread.currentThread().getName();
        }
    }

    private static class PlainLifecycle implements SmartLifecycle {

        protected volatile boolean running = true;

        @Override
        public void start() {
            running = true;
        }

        @Override
        public void stop() {
            running = false;
        }

        @Override
        public boolean isRunning() {
            return running;
        }
    }
}
