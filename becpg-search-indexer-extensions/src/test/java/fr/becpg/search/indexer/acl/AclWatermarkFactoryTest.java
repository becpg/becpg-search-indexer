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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;

import fr.becpg.search.indexer.acl.AclWatermark.ProcessedChangeSet;
import fr.becpg.search.indexer.acl.AclWatermarkFactory.AclRunRecord;

class AclWatermarkFactoryTest {

    private static final AclChangeWindow WINDOW = new AclChangeWindow(1000L, 2000L);
    private static final AclReindexRunResult COMPLETED = new AclReindexRunResult(BatchStatus.COMPLETED, 5, 4, 0, "");
    private static final AclReindexRunResult FAILED = new AclReindexRunResult(BatchStatus.FAILED, 2, 0, 0, "boom");

    private final AclWatermarkFactory factory = new AclWatermarkFactory(Duration.ofMillis(500), 10);

    @Test
    void completedRunMovesTheAnchorToTheWindowEnd() {
        AclWatermark next = factory.next(Optional.empty(), new AclRunRecord(WINDOW, COMPLETED, List.of()));

        assertEquals(1000L, next.getLastSuccessfulFromTimeEpochMs());
        assertEquals(2000L, next.getLastSuccessfulToTimeEpochMs());
        assertEquals("COMPLETED", next.getLastRunStatus());
        assertEquals(5L, next.getLastRunReadCount());
        assertEquals(4L, next.getLastRunWriteCount());
    }

    @Test
    void failedRunKeepsTheAnchorAndTheRememberedChangeSets() {
        AclWatermark previous = watermark(900L, new ProcessedChangeSet(1L, 1800L));

        AclWatermark next = factory.next(Optional.of(previous), new AclRunRecord(WINDOW, FAILED, List.of(new AclChangeSetRef(2L, 1900L))));

        assertEquals(900L, next.getLastSuccessfulToTimeEpochMs());
        assertEquals("FAILED", next.getLastRunStatus());
        assertEquals(2000L, next.getLastRunToTimeEpochMs());
        assertEquals(Set.of(1L), AclWatermarkFactory.processedChangeSetIds(Optional.of(next)));
    }

    @Test
    void rememberedChangeSetsAreThoseTheNextWindowStillOverlaps() {
        AclWatermark previous = watermark(1000L, new ProcessedChangeSet(1L, 1400L), new ProcessedChangeSet(2L, 1600L));
        List<AclChangeSetRef> visited = List.of(new AclChangeSetRef(3L, 1499L), new AclChangeSetRef(4L, 1500L));

        AclWatermark next = factory.next(Optional.of(previous), new AclRunRecord(WINDOW, COMPLETED, visited));

        assertEquals(Set.of(2L, 4L), AclWatermarkFactory.processedChangeSetIds(Optional.of(next)));
    }

    @Test
    void capKeepsTheMostRecentChangeSets() {
        AclWatermarkFactory cappedFactory = new AclWatermarkFactory(Duration.ofMillis(1000), 2);
        List<AclChangeSetRef> visited = List.of(new AclChangeSetRef(1L, 1100L), new AclChangeSetRef(2L, 1300L), new AclChangeSetRef(3L, 1200L));

        AclWatermark next = cappedFactory.next(Optional.empty(), new AclRunRecord(WINDOW, COMPLETED, visited));

        assertEquals(Set.of(2L, 3L), AclWatermarkFactory.processedChangeSetIds(Optional.of(next)));
    }

    @Test
    void lastSuccessfulToIsEmptyBeforeTheFirstSuccess() {
        assertTrue(AclWatermarkFactory.lastSuccessfulTo(Optional.empty()).isEmpty());
        assertTrue(AclWatermarkFactory.lastSuccessfulTo(Optional.of(new AclWatermark())).isEmpty());
        assertEquals(OptionalLong.of(900L), AclWatermarkFactory.lastSuccessfulTo(Optional.of(watermark(900L))));
    }

    private static AclWatermark watermark(long lastSuccessfulTo, ProcessedChangeSet... processed) {
        AclWatermark watermark = new AclWatermark();
        watermark.setLastSuccessfulToTimeEpochMs(lastSuccessfulTo);
        watermark.setProcessedChangeSets(new ArrayList<>(List.of(processed)));
        return watermark;
    }
}
