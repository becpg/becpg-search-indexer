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
package fr.becpg.search.indexer.filter;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Clears the {@link WrittenNodeCache} when a time window starts before the overlap of the last completed one.
 * <p>
 * Consecutive continuous windows start {@code overlap} before the end of the previous one, which is where the deduplication pays. A window starting earlier means that someone rewound the watermark (or asked for an admin reindex) precisely to have the nodes written again, for instance after a mapping or namespace prefix change: the cache must not stand in the way. Thread-safe.
 */
public class WindowRewindGuard {

    private static final Logger LOGGER = LoggerFactory.getLogger(WindowRewindGuard.class);
    private static final long NO_WINDOW = Long.MIN_VALUE;
    private static final long TOLERANCE_MS = 1_000L;

    private final WrittenNodeCache cache;
    private final long overlapMs;
    private final AtomicLong lastCompletedToTime = new AtomicLong(NO_WINDOW);

    /**
     * @param cache the nodes already written
     * @param overlap the overlap of consecutive continuous windows ({@code alfresco.reindex.continuous.overlap})
     */
    public WindowRewindGuard(WrittenNodeCache cache, Duration overlap) {
        this.cache = cache;
        this.overlapMs = overlap.toMillis();
    }

    /**
     * Called when a time window starts.
     *
     * @param fromTimeMs the start of the window, in epoch milliseconds
     */
    public void onWindowStart(long fromTimeMs) {
        long lastToTime = lastCompletedToTime.get();
        if (lastToTime != NO_WINDOW && fromTimeMs < lastToTime - overlapMs - TOLERANCE_MS) {
            LOGGER.info("Time window rewound to {} (last window ended at {}): forgetting {} written nodes",
                    fromTimeMs, lastToTime, cache.size());
            cache.clear();
        }
    }

    /**
     * Called when a time window completed successfully.
     *
     * @param toTimeMs the end of the window, in epoch milliseconds
     */
    public void onWindowCompleted(long toTimeMs) {
        lastCompletedToTime.accumulateAndGet(toTimeMs, Math::max);
    }
}
