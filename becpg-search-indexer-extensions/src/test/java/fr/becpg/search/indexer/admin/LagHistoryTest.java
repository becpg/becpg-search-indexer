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
package fr.becpg.search.indexer.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

class LagHistoryTest {

    private final LagHistory history = new LagHistory(Duration.ofMinutes(10));

    @Test
    void emptyWithoutSamples() {
        assertEquals(OptionalLong.empty(), history.estimateRemainingSeconds());
    }

    @Test
    void zeroWhenNoLag() {
        history.record(1_000L, 0L);

        assertEquals(OptionalLong.of(0L), history.estimateRemainingSeconds());
    }

    @Test
    void estimatesFromDecreasingLag() {
        history.record(0L, 1_000L);
        history.record(100_000L, 800L);

        // 200 s of lag cleared in 100 s: 2 s per second, so 800 s of lag need 400 s.
        assertEquals(OptionalLong.of(400L), history.estimateRemainingSeconds());
    }

    @Test
    void emptyWhenLagGrows() {
        history.record(0L, 100L);
        history.record(10_000L, 150L);

        assertEquals(OptionalLong.empty(), history.estimateRemainingSeconds());
    }

    @Test
    void dropsSamplesOlderThanWindow() {
        history.record(0L, 10_000L);
        history.record(Duration.ofMinutes(20).toMillis(), 100L);
        history.record(Duration.ofMinutes(20).toMillis() + 10_000L, 100L);

        assertEquals(OptionalLong.empty(), history.estimateRemainingSeconds());
    }
}
