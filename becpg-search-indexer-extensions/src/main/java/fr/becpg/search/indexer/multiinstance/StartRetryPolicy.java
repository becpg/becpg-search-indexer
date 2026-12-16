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
