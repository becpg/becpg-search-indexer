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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.batch.core.BatchStatus;

import fr.becpg.search.indexer.acl.AclWatermark.ProcessedChangeSet;

class AclChangeTrackingServiceTest {

    private static final long MINUTE = 60_000L;
    private static final long NOW = 1000 * MINUTE;
    private static final AclReindexRunResult COMPLETED = new AclReindexRunResult(BatchStatus.COMPLETED, 3, 3, 0, "");

    private AclReindexJobLauncher jobLauncher;
    private AclWatermarkStore watermarkStore;
    private AclTrackingRunContext runContext;
    private AclTrackingProperties properties;
    private AclWriteFailureCounter failureCounter;
    private AclChangeTrackingService service;

    @BeforeEach
    void setUp() {
        jobLauncher = mock(AclReindexJobLauncher.class);
        watermarkStore = mock(AclWatermarkStore.class);
        runContext = new AclTrackingRunContext();
        properties = new AclTrackingProperties();
        failureCounter = new AclWriteFailureCounter();
        AclTrackingCollaborators collaborators = new AclTrackingCollaborators(jobLauncher, watermarkStore,
                new AclWindowPlanner(properties.getOverlap(), properties.getMaxWindow(), properties.getInitialLookback()),
                new AclWatermarkFactory(properties.getOverlap(), properties.getMaxRememberedChangeSets()), runContext,
                failureCounter);
        service = new AclChangeTrackingService(collaborators, properties, Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC));
    }

    @AfterEach
    void tearDown() {
        service.destroy();
    }

    @Test
    void completedRunAdvancesTheWatermark() {
        when(watermarkStore.read()).thenReturn(Optional.of(watermark(NOW - 5 * MINUTE)));
        when(jobLauncher.launch(any())).thenReturn(COMPLETED);

        boolean catchingUp = service.runCycle();

        assertFalse(catchingUp);
        verify(jobLauncher).launch(new AclChangeWindow(NOW - 15 * MINUTE, NOW));
        assertEquals(NOW, storedWatermark().getLastSuccessfulToTimeEpochMs());
        assertTrue(service.isCaughtUpTo(NOW - 1));
        assertFalse(service.isCaughtUpTo(NOW));
    }

    @Test
    void failedRunKeepsTheAnchorAndFails() {
        when(watermarkStore.read()).thenReturn(Optional.of(watermark(NOW - 5 * MINUTE)));
        when(jobLauncher.launch(any())).thenReturn(new AclReindexRunResult(BatchStatus.FAILED, 1, 0, 0, "db down"));

        assertThrows(AclTrackingException.class, service::runCycle);

        AclWatermark stored = storedWatermark();
        assertEquals(NOW - 5 * MINUTE, stored.getLastSuccessfulToTimeEpochMs());
        assertEquals("FAILED", stored.getLastRunStatus());
    }

    @Test
    void runWithSkippedItemsKeepsTheAnchor() {
        when(watermarkStore.read()).thenReturn(Optional.of(watermark(NOW - 5 * MINUTE)));
        when(jobLauncher.launch(any())).thenReturn(new AclReindexRunResult(BatchStatus.COMPLETED, 1000, 0, 1, ""));

        assertThrows(AclTrackingException.class, service::runCycle);

        assertEquals(NOW - 5 * MINUTE, storedWatermark().getLastSuccessfulToTimeEpochMs());
    }

    @Test
    void runWithRefusedDocumentsKeepsTheAnchorAndTheChangeSets() {
        when(watermarkStore.read()).thenReturn(Optional.of(watermark(NOW - 5 * MINUTE)));
        when(jobLauncher.launch(any())).thenAnswer(invocation -> {
            runContext.recordVisited(new AclChangeSetRef(7L, NOW - MINUTE));
            failureCounter.listenerDelegatingTo(null).onBulkItemFailure(1L, "workspace://SpacesStore/a", NOW, "429", "rejected");
            return COMPLETED;
        });

        assertThrows(AclTrackingException.class, service::runCycle);

        AclWatermark stored = storedWatermark();
        assertEquals(NOW - 5 * MINUTE, stored.getLastSuccessfulToTimeEpochMs());
        assertTrue(AclWatermarkFactory.processedChangeSetIds(Optional.of(stored)).isEmpty());
    }

    @Test
    void errorInACycleIsReportedAndDoesNotEscape() {
        when(watermarkStore.read()).thenThrow(new NoClassDefFoundError("missing"));

        service.runCycles();

        assertEquals(1, service.getStatus().consecutiveFailures());
        assertEquals("missing", service.getStatus().lastError());
    }

    @Test
    void oldWatermarkReportsMoreWindowsToCatchUp() {
        when(watermarkStore.read()).thenReturn(Optional.of(watermark(NOW - 120 * MINUTE)));
        when(jobLauncher.launch(any())).thenReturn(COMPLETED);

        assertTrue(service.runCycle());
        verify(jobLauncher).launch(new AclChangeWindow(NOW - 130 * MINUTE, NOW - 100 * MINUTE));
    }

    @Test
    void processedChangeSetsAreHandedToTheRunAsExclusions() {
        AclWatermark previous = watermark(NOW - 5 * MINUTE);
        previous.setProcessedChangeSets(List.of(new ProcessedChangeSet(42L, NOW - 6 * MINUTE)));
        when(watermarkStore.read()).thenReturn(Optional.of(previous));
        when(jobLauncher.launch(any())).thenReturn(COMPLETED);

        service.runCycle();

        assertEquals(Set.of(42L), runContext.getExcludedChangeSetIds());
    }

    @Test
    void visitedChangeSetsAreRememberedInTheWatermark() {
        when(watermarkStore.read()).thenReturn(Optional.empty());
        when(jobLauncher.launch(any())).thenAnswer(invocation -> {
            runContext.recordVisited(new AclChangeSetRef(7L, NOW - MINUTE));
            return COMPLETED;
        });

        service.runCycle();

        assertEquals(Set.of(7L), AclWatermarkFactory.processedChangeSetIds(Optional.of(storedWatermark())));
    }

    @Test
    void requestedCycleIsRefusedWhileStopped() {
        assertFalse(service.requestCycle());
        verify(watermarkStore, never()).read();
    }

    @Test
    void idleWhenThereIsNoNewWindow() {
        when(watermarkStore.read()).thenReturn(Optional.of(watermark(NOW + 20 * MINUTE)));

        assertFalse(service.runCycle());
        verify(jobLauncher, never()).launch(any());
        verify(watermarkStore, never()).write(any());
    }

    @Test
    void failedCycleIsReportedInTheStatus() {
        when(watermarkStore.read()).thenThrow(new AclTrackingException("search engine down"));

        service.runCycles();

        AclTrackingStatus status = service.getStatus();
        assertEquals(1, status.consecutiveFailures());
        assertEquals("search engine down", status.lastError());
        assertEquals(NOW, status.lastCycleEndEpochMs());
    }

    @Test
    void successfulCycleClearsTheFailures() {
        when(watermarkStore.read()).thenThrow(new AclTrackingException("search engine down")).thenReturn(Optional.of(watermark(NOW)));
        when(jobLauncher.launch(any())).thenReturn(COMPLETED);

        service.runCycles();
        service.runCycles();

        AclTrackingStatus status = service.getStatus();
        assertEquals(0, status.consecutiveFailures());
        assertNull(status.lastError());
        assertNotNull(status.lastRunStatus());
    }

    @Test
    void backoffStartsFromTheCatchUpIntervalAndDoublesUpToTheMaximum() {
        properties.setCatchUpPollingInterval(Duration.ofSeconds(1));
        properties.setMaxPollingInterval(Duration.ofMinutes(5));

        assertEquals(2_000L, service.computeBackoff(1));
        assertEquals(4_000L, service.computeBackoff(2));
        assertEquals(300_000L, service.computeBackoff(10));
        assertEquals(300_000L, service.computeBackoff(100));
    }

    private AclWatermark storedWatermark() {
        ArgumentCaptor<AclWatermark> captor = ArgumentCaptor.forClass(AclWatermark.class);
        verify(watermarkStore).write(captor.capture());
        return captor.getValue();
    }

    private static AclWatermark watermark(long lastSuccessfulTo) {
        AclWatermark watermark = new AclWatermark();
        watermark.setLastSuccessfulToTimeEpochMs(lastSuccessfulTo);
        return watermark;
    }
}
