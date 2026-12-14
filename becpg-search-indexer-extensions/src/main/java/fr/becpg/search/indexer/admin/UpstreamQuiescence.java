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
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Waits until the upstream scheduler has no {@code reindexByDate} execution in flight.
 * <p>
 * Once stopped, the scheduler still finishes its current cycle, and a cycle that is catching up chains several windows separated by {@code catchUpPollingInterval} (1 s by default). The wait therefore requires the scheduler to be idle for a whole quiet period, longer than that interval, before an admin job may write to the index: the writers carry no version, so two jobs writing the same node could leave an older state in the index.
 */
public class UpstreamQuiescence {

    private static final long POLL_MILLIS = 250L;

    private final BooleanSupplier upstreamBusy;
    private final Duration quietPeriod;
    private final Duration timeout;
    private final LongSupplier nowMillis;
    private final Sleeper sleeper;

    /**
     * Creates the waiter.
     *
     * @param upstreamBusy tells whether an upstream window is running
     * @param quietPeriod how long the scheduler must stay idle
     * @param timeout how long to wait at most
     * @param nowMillis the clock
     * @param sleeper the pause between two checks
     */
    public UpstreamQuiescence(BooleanSupplier upstreamBusy, Duration quietPeriod, Duration timeout,
            LongSupplier nowMillis, Sleeper sleeper) {
        this.upstreamBusy = upstreamBusy;
        this.quietPeriod = quietPeriod;
        this.timeout = timeout;
        this.nowMillis = nowMillis;
        this.sleeper = sleeper;
    }

    /**
     * Blocks until the scheduler has been idle for the quiet period.
     *
     * @throws TimeoutException when it is still busy after the timeout
     * @throws InterruptedException when the waiting thread is interrupted
     */
    public void awaitQuiet() throws TimeoutException, InterruptedException {
        long deadline = nowMillis.getAsLong() + timeout.toMillis();
        long quietSince = -1L;
        while (true) {
            long now = nowMillis.getAsLong();
            quietSince = nextQuietSince(quietSince, now);
            if (quietSince >= 0 && now - quietSince >= quietPeriod.toMillis()) {
                return;
            }
            if (now >= deadline) {
                throw new TimeoutException("Continuous reindexing still busy after " + timeout);
            }
            sleeper.sleep(POLL_MILLIS);
        }
    }

    private long nextQuietSince(long quietSince, long now) {
        if (upstreamBusy.getAsBoolean()) {
            return -1L;
        }
        return quietSince >= 0 ? quietSince : now;
    }

    /**
     * Pause between two checks, replaceable in tests.
     */
    @FunctionalInterface
    public interface Sleeper {

        /**
         * Sleeps.
         *
         * @param millis the duration
         * @throws InterruptedException when interrupted
         */
        void sleep(long millis) throws InterruptedException;
    }
}
