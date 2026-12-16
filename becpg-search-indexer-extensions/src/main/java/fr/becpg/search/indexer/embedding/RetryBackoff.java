/*-
 * #%L
 * beCPG Search Indexer :: Extensions
 * %%
 * Copyright (C) 2026 beCPG
 * %%
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Lesser Public License for more details.
 * 
 * You should have received a copy of the GNU General Lesser Public
 * License along with this program.  If not, see
 * <http://www.gnu.org/licenses/lgpl-3.0.html>.
 * #L%
 */
package fr.becpg.search.indexer.embedding;

/**
 * Exponential backoff between the attempts of a batch.
 *
 * @param maxAttempts the attempts of a batch, at least one
 * @param initialDelayMs the pause after the first failed attempt
 * @param maxDelayMs the longest pause
 */
public record RetryBackoff(int maxAttempts, long initialDelayMs, long maxDelayMs) {

    private static final int MAX_SHIFT = 30;

    /**
     * @param failedAttempt the attempt that just failed, from 1
     * @return the pause before the next attempt: the initial delay doubled after each failure, capped
     */
    public long delayMs(int failedAttempt) {
        int shift = Math.min(Math.max(failedAttempt - 1, 0), MAX_SHIFT);
        long delay = Math.max(initialDelayMs, 0) << shift;
        return Math.min(delay, maxDelayMs);
    }

    /**
     * @param failedAttempt the attempt that just failed, from 1
     * @return whether another attempt is allowed
     */
    public boolean allowsRetryAfter(int failedAttempt) {
        return failedAttempt < Math.max(maxAttempts, 1);
    }
}
