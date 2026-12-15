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
