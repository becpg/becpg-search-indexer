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
package fr.becpg.search.indexer.startup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch._types.mapping.DynamicMapping;
import org.opensearch.client.opensearch._types.mapping.TypeMapping;
import org.springframework.context.SmartLifecycle;

class ContentIndexReadinessGateTest {

    private static final String INDEX = "becpg";
    private static final Duration POLL = Duration.ofSeconds(2);

    private final SteppingClock clock = new SteppingClock();
    private final List<Duration> pauses = new ArrayList<>();

    @Test
    void startsAtOnceWhenTheMappingIsInstalled() {
        ContentIndexReadinessGate gate = gate(index -> true, Duration.ofMinutes(1));

        gate.start();

        assertTrue(gate.isRunning());
        assertTrue(pauses.isEmpty());
    }

    @Test
    void waitsUntilTheRepositoryInstallsTheMapping() {
        int[] reads = {0};
        ContentIndexReadinessGate gate = gate(index -> ++reads[0] > 3, Duration.ofMinutes(1));

        gate.start();

        assertEquals(3, pauses.size());
        assertTrue(gate.isRunning());
    }

    @Test
    void failsTheStartUpAfterTheTimeout() {
        ContentIndexReadinessGate gate = gate(index -> false, Duration.ofSeconds(5));

        assertThrows(IllegalStateException.class, gate::start);
        assertFalse(gate.isRunning());
    }

    @Test
    void startsBeforeTheDefaultPhase() {
        assertTrue(gate(index -> true, Duration.ofMinutes(1)).getPhase() < SmartLifecycle.DEFAULT_PHASE);
    }

    @Test
    void onlyAStaticMappingIsTheRepositoryOne() {
        assertTrue(OpenSearchContentIndexMappingProbe.isStatic(TypeMapping.of(m -> m.dynamic(DynamicMapping.False))));
        assertFalse(OpenSearchContentIndexMappingProbe.isStatic(TypeMapping.of(m -> m)));
        assertFalse(OpenSearchContentIndexMappingProbe.isStatic(null));
    }

    private ContentIndexReadinessGate gate(ContentIndexMappingProbe probe, Duration timeout) {
        return new ContentIndexReadinessGate(probe, () -> INDEX, new ContentIndexReadinessGate.GateTiming(POLL, timeout, clock,
                duration -> {
                    pauses.add(duration);
                    clock.advance(duration);
                }));
    }

    private static final class SteppingClock extends Clock {

        private long millis;

        void advance(Duration duration) {
            millis += duration.toMillis();
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(millis);
        }
    }
}
