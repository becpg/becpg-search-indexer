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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;

class UpstreamQuiescenceTest {

    private final MutableClock clock = new MutableClock(0L);

    @Test
    void returnsAfterQuietPeriod() {
        UpstreamQuiescence quiescence = quiescence(() -> false, Duration.ofMinutes(1));

        assertDoesNotThrow(quiescence::awaitQuiet);
    }

    @Test
    void restartsQuietPeriodWhenBusyAgain() {
        AtomicInteger calls = new AtomicInteger();
        UpstreamQuiescence quiescence = quiescence(() -> {
            int call = calls.incrementAndGet();
            return call == 1 || call == 5;
        }, Duration.ofMinutes(1));

        assertDoesNotThrow(quiescence::awaitQuiet);
    }

    @Test
    void timesOutWhenAlwaysBusy() {
        UpstreamQuiescence quiescence = quiescence(() -> true, Duration.ofSeconds(10));

        assertThrows(TimeoutException.class, quiescence::awaitQuiet);
    }

    private UpstreamQuiescence quiescence(BooleanSupplier busy, Duration timeout) {
        return new UpstreamQuiescence(busy, Duration.ofSeconds(1), timeout, clock::millis, clock::advance);
    }
}
