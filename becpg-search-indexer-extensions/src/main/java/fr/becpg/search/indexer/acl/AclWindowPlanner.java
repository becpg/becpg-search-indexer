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

import java.time.Duration;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Computes the next commit-time window from the watermark, the same way the upstream continuous
 * reindexing does: start {@code overlap} before the watermark, stop at now or after {@code maxWindow}.
 * <p>
 * Unlike upstream, there is no maximum gap age: skipping ACL changes would leave stale permissions in
 * the index, so an old watermark is caught up window by window instead of being fast-forwarded. Without
 * a watermark, the first window starts {@code initialLookback} before now, to cover the ACL changes made
 * between the last full reindex and the first start of the tracker.
 */
public class AclWindowPlanner {

    private final long overlapMs;
    private final long maxWindowMs;
    private final long initialLookbackMs;

    /**
     * @param overlap how far before the watermark each window starts; zero or positive
     * @param maxWindow longest window; must be greater than the overlap, or the watermark never moves
     * @param initialLookback how far before now the very first window starts; positive
     * @throws IllegalArgumentException if the durations cannot make progress
     */
    public AclWindowPlanner(Duration overlap, Duration maxWindow, Duration initialLookback) {
        if (overlap.isNegative() || initialLookback.isNegative() || initialLookback.isZero() || maxWindow.compareTo(overlap) <= 0) {
            throw new IllegalArgumentException("becpg.acl-tracking.max-window (" + maxWindow
                    + ") must be greater than becpg.acl-tracking.overlap (" + overlap
                    + ") and the initial lookback must be positive");
        }
        this.overlapMs = overlap.toMillis();
        this.maxWindowMs = maxWindow.toMillis();
        this.initialLookbackMs = initialLookback.toMillis();
    }

    /**
     * Plans the next window.
     *
     * @param lastSuccessfulToEpochMs end of the last successful window, empty on the first run
     * @param nowEpochMs current time
     * @return the window to scan, empty when there is nothing new to scan
     */
    public Optional<AclWindowPlan> plan(OptionalLong lastSuccessfulToEpochMs, long nowEpochMs) {
        long from = lastSuccessfulToEpochMs.isPresent() ? lastSuccessfulToEpochMs.getAsLong() - overlapMs
                : nowEpochMs - initialLookbackMs;
        long maxEnd = from + maxWindowMs;
        long to = Math.min(maxEnd, nowEpochMs);
        if (from >= to) {
            return Optional.empty();
        }
        return Optional.of(new AclWindowPlan(new AclChangeWindow(from, to), maxEnd < nowEpochMs));
    }
}
