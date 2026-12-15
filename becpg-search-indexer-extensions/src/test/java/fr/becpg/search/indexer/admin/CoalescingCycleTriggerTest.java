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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class CoalescingCycleTriggerTest {

    private final FakeScheduler scheduler = new FakeScheduler();
    private final AtomicInteger lookups = new AtomicInteger();
    private final CoalescingCycleTrigger trigger = new CoalescingCycleTrigger(() -> {
        lookups.incrementAndGet();
        return Optional.of(scheduler);
    });

    @Test
    void queuesOneCycleOnTheSchedulerThread() {
        assertEquals(CycleTrigger.PokeOutcome.TRIGGERED, trigger.poke());

        scheduler.runQueuedTasks();

        assertEquals(1, scheduler.cycles);
    }

    @Test
    void coalescesRequestsWhileACycleIsQueued() {
        trigger.poke();

        assertEquals(CycleTrigger.PokeOutcome.COALESCED, trigger.poke());
        scheduler.runQueuedTasks();

        assertEquals(1, scheduler.cycles);
    }

    @Test
    void queuesTheNextCycleOnceTheQueuedOneStarted() {
        trigger.poke();
        scheduler.runQueuedTasks();

        assertEquals(CycleTrigger.PokeOutcome.TRIGGERED, trigger.poke());
        scheduler.runQueuedTasks();

        assertEquals(2, scheduler.cycles);
    }

    @Test
    void skipsAQueuedCycleWhenPausedMeanwhile() {
        trigger.poke();
        scheduler.active = false;

        scheduler.runQueuedTasks();

        assertEquals(0, scheduler.cycles);
    }

    @Test
    void isUnavailableWhilePaused() {
        scheduler.active = false;

        assertEquals(CycleTrigger.PokeOutcome.UNAVAILABLE, trigger.poke());
    }

    @Test
    void isUnavailableWithoutContinuousIndexing() {
        CoalescingCycleTrigger oneShot = new CoalescingCycleTrigger(Optional::empty);

        assertEquals(CycleTrigger.PokeOutcome.UNAVAILABLE, oneShot.poke());
    }

    @Test
    void recoversFromARejectedTask() {
        scheduler.rejecting = true;
        assertEquals(CycleTrigger.PokeOutcome.UNAVAILABLE, trigger.poke());

        scheduler.rejecting = false;

        assertEquals(CycleTrigger.PokeOutcome.TRIGGERED, trigger.poke());
    }

    @Test
    void looksTheSchedulerUpOnce() {
        trigger.poke();
        trigger.poke();

        assertEquals(1, lookups.get());
    }

    private static final class FakeScheduler implements CycleScheduler {

        private final List<Runnable> tasks = new ArrayList<>();
        private boolean active = true;
        private boolean rejecting;
        private int cycles;

        @Override
        public boolean isActive() {
            return active;
        }

        @Override
        public void submit(Runnable task) {
            if (rejecting) {
                throw new RejectedExecutionException("shut down");
            }
            tasks.add(task);
        }

        @Override
        public void runCycle() {
            cycles++;
        }

        void runQueuedTasks() {
            List<Runnable> pending = new ArrayList<>(tasks);
            tasks.clear();
            pending.forEach(Runnable::run);
        }
    }
}
