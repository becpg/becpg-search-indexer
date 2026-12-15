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

import java.util.Optional;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link CycleTrigger} that queues at most one extra cycle on the upstream scheduler thread.
 * <p>
 * The cycle runs on the single thread of the upstream {@code ContinuousReindexingService}, so it can never overlap a scheduled cycle (two cycles would race on the watermark, whose optimistic concurrency guard terminates the JVM). A request arriving while a cycle is queued but not started is served by that cycle; a request arriving while a cycle runs queues the next one, which will see the transactions committed after the running cycle started. A queued cycle is skipped when the indexing has been paused meanwhile. Thread-safe.
 */
public class CoalescingCycleTrigger implements CycleTrigger {

    private static final Logger LOGGER = LoggerFactory.getLogger(CoalescingCycleTrigger.class);

    private final Supplier<Optional<CycleScheduler>> schedulerLookup;
    private final AtomicBoolean queued = new AtomicBoolean();
    private volatile Optional<CycleScheduler> scheduler;

    /**
     * @param schedulerLookup finds the upstream scheduler (absent in one-shot mode); called once, on the first request
     */
    public CoalescingCycleTrigger(Supplier<Optional<CycleScheduler>> schedulerLookup) {
        this.schedulerLookup = schedulerLookup;
    }

    @Override
    public PokeOutcome poke() {
        Optional<CycleScheduler> target = scheduler().filter(CycleScheduler::isActive);
        if (target.isEmpty()) {
            return PokeOutcome.UNAVAILABLE;
        }
        if (!queued.compareAndSet(false, true)) {
            return PokeOutcome.COALESCED;
        }
        return queue(target.get());
    }

    private Optional<CycleScheduler> scheduler() {
        Optional<CycleScheduler> resolved = scheduler;
        if (resolved == null) {
            resolved = schedulerLookup.get();
            scheduler = resolved;
        }
        return resolved;
    }

    private PokeOutcome queue(CycleScheduler target) {
        try {
            target.submit(() -> runQueued(target));
            return PokeOutcome.TRIGGERED;
        } catch (RejectedExecutionException e) {
            queued.set(false);
            LOGGER.debug("Continuous indexing thread refused the cycle: {}", e.getMessage());
            return PokeOutcome.UNAVAILABLE;
        }
    }

    private void runQueued(CycleScheduler target) {
        queued.set(false);
        if (target.isActive()) {
            target.runCycle();
        }
    }
}
