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
package fr.becpg.search.indexer.multiinstance;

import java.time.Duration;

/**
 * Delay before starting again a child that failed to start: {@code initialDelay}, doubled at each failure in a row, capped at {@code maxDelay}.
 *
 * @param initialDelay the delay after the first failure
 * @param maxDelay the longest delay
 */
public record StartRetryPolicy(Duration initialDelay, Duration maxDelay) {

    /**
     * @param failures the start failures in a row, at least 1
     * @return the delay before the next attempt
     */
    public Duration delayAfter(int failures) {
        Duration delay = initialDelay;
        for (int failure = 1; failure < failures && delay.compareTo(maxDelay) < 0; failure++) {
            delay = delay.multipliedBy(2);
        }
        return delay.compareTo(maxDelay) > 0 ? maxDelay : delay;
    }
}
