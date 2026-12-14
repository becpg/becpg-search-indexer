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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

class StatusAssemblerTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    @Test
    void computesLagInSecondsNeverNegative() {
        assertEquals(5L, StatusAssembler.lagSeconds(1_000L, 6_500L));
        assertEquals(0L, StatusAssembler.lagSeconds(10_000L, 6_500L));
        assertNull(StatusAssembler.lagSeconds(null, 6_500L));
        assertNull(StatusAssembler.lagSeconds(1_000L, null));
    }

    @Test
    void assemblesMonitorCompatibleFields() {
        InstanceMetrics metrics = new InstanceMetrics();
        metrics.setWatermark(watermark(1_000_000L, LastCycle.COMPLETED));
        metrics.setDbMaxCommitTimeMs(1_042_000L);
        metrics.setTransactionsRemaining(12L);
        metrics.setEstimatedCatchUpSeconds(30L);
        metrics.setDeadLetterSize(3L);
        metrics.setNodesInIndex(1_234L);
        metrics.setStoreSizeBytes(2L * 1024 * 1024 * 1024);
        metrics.setClusterHealth("green");
        metrics.setState(IndexerStateResolver.RUNNING);

        InstanceStatus status = StatusAssembler.assemble("inst1", metrics, NOW);

        assertEquals("inst1", status.id());
        assertEquals(42L, status.lagSeconds());
        assertEquals("42 s", status.searchLag());
        assertEquals("30 s", status.approxTransactionsIndexingTimeRemaining());
        assertEquals(12L, status.approxTransactionsRemaining());
        assertEquals(3L, status.errorNodes());
        assertEquals(1_234L, status.nodesInIndex());
        assertEquals(2.0d, status.onDisk());
        assertEquals("1970-01-01T00:16:40Z", status.watermark());
        assertEquals(LastCycle.COMPLETED, status.lastCycle().status());
        assertNull(status.outboxBacklog());
        assertNull(status.lastError());
    }

    @Test
    void missingWatermarkLeavesLagUnknown() {
        InstanceStatus status = StatusAssembler.assemble("inst1", new InstanceMetrics(), NOW);

        assertNull(status.watermarkEpochMs());
        assertNull(status.lagSeconds());
        assertNull(status.searchLag());
        assertNull(status.lastCycle());
    }

    @Test
    void lastErrorPrefersProbeFailures() {
        LastCycle failedCycle = LastCycle.of(watermark(1L, "FAILED"));
        AdminJobState failedJob = new AdminJobState("replay-dlq", AdminJobState.FAILED, 0L, 1L, "boom");

        assertEquals("database: down", StatusAssembler.lastErrorOf(List.of("database: down"), failedCycle, failedJob));
        assertEquals("Last cycle ended with status FAILED", StatusAssembler.lastErrorOf(List.of(), failedCycle, failedJob));
        assertEquals("Admin job failed: boom", StatusAssembler.lastErrorOf(List.of(), null, failedJob));
        assertNull(StatusAssembler.lastErrorOf(List.of(), null, null));
    }

    @Test
    void roundsGigabytes() {
        assertEquals(0.001d, StatusAssembler.gigabytesOf(1_500_000L));
        assertNull(StatusAssembler.gigabytesOf(null));
    }

    private static IndexerWatermark watermark(long anchor, String lastRunStatus) {
        IndexerWatermark watermark = new IndexerWatermark();
        watermark.setLastSuccessfulToTimeEpochMs(anchor);
        watermark.setLastRunStatus(lastRunStatus);
        return watermark;
    }
}
