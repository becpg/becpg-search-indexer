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
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.OptionalLong;

/**
 * Recent lag samples of one instance, used to estimate how long the indexer needs to catch up.
 * <p>
 * The estimate divides the current lag by the rate at which the lag dropped over the retained window. Thread-safe: every public method is synchronized.
 */
public class LagHistory {

    private static final double MILLIS_PER_SECOND = 1000d;

    private final Duration window;
    private final Deque<Sample> samples = new ArrayDeque<>();

    /**
     * Creates a history.
     *
     * @param window how far back samples are kept
     */
    public LagHistory(Duration window) {
        this.window = window;
    }

    /**
     * Adds a sample and drops the ones older than the window.
     *
     * @param atEpochMs when the lag was measured
     * @param lagSeconds the measured lag
     */
    public synchronized void record(long atEpochMs, long lagSeconds) {
        samples.addLast(new Sample(atEpochMs, lagSeconds));
        long oldestKept = atEpochMs - window.toMillis();
        while (samples.size() > 1 && samples.peekFirst().atEpochMs() < oldestKept) {
            samples.removeFirst();
        }
    }

    /**
     * Estimates the seconds left before the lag reaches zero.
     *
     * @return 0 when there is no lag, empty when the lag is not decreasing or there are too few samples
     */
    public synchronized OptionalLong estimateRemainingSeconds() {
        if (samples.isEmpty()) {
            return OptionalLong.empty();
        }
        Sample newest = samples.peekLast();
        if (newest.lagSeconds() == 0) {
            return OptionalLong.of(0L);
        }
        return estimateFromTrend(samples.peekFirst(), newest);
    }

    private static OptionalLong estimateFromTrend(Sample oldest, Sample newest) {
        long lagDrop = oldest.lagSeconds() - newest.lagSeconds();
        double elapsedSeconds = (newest.atEpochMs() - oldest.atEpochMs()) / MILLIS_PER_SECOND;
        if (lagDrop <= 0 || elapsedSeconds <= 0) {
            return OptionalLong.empty();
        }
        double dropPerSecond = lagDrop / elapsedSeconds;
        return OptionalLong.of((long) Math.ceil(newest.lagSeconds() / dropPerSecond));
    }

    private record Sample(long atEpochMs, long lagSeconds) {
    }
}
