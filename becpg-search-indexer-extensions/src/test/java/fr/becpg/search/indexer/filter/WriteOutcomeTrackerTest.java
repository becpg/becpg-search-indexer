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
package fr.becpg.search.indexer.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WriteOutcomeTrackerTest {

    private static final String UUID = "0f1e2d3c-aaaa-bbbb-cccc-111122223333";
    private static final String NODE_REF = "workspace://SpacesStore/" + UUID;

    private final WriteOutcomeTracker tracker = new WriteOutcomeTracker(100);

    @Test
    void acceptsANodeWithoutReportedFailure() {
        assertTrue(tracker.consume(new WriteOutcomeTracker.WrittenNode(1L, NODE_REF, false)));
    }

    @Test
    void refusesANodeWhoseBulkItemFailed() {
        tracker.recordFailure(1L, null);

        assertFalse(tracker.consume(new WriteOutcomeTracker.WrittenNode(1L, NODE_REF, false)));
    }

    @Test
    void refusesANodeFailedUnderItsDocumentId() {
        tracker.recordFailure(null, UUID);

        assertFalse(tracker.consume(new WriteOutcomeTracker.WrittenNode(1L, NODE_REF, false)));
    }

    @Test
    void refusesANodeWhoseExpectedTextWasNotIndexed() {
        assertFalse(tracker.consume(new WriteOutcomeTracker.WrittenNode(1L, NODE_REF, true)));
    }

    @Test
    void acceptsANodeWhoseExpectedTextWasIndexed() {
        tracker.recordContentIndexed(UUID);

        assertTrue(tracker.consume(new WriteOutcomeTracker.WrittenNode(1L, NODE_REF, true)));
    }

    @Test
    void consumesTheOutcomesOfANode() {
        tracker.recordFailure(1L, NODE_REF);
        tracker.discard(new WriteOutcomeTracker.WrittenNode(1L, NODE_REF, false));

        assertTrue(tracker.consume(new WriteOutcomeTracker.WrittenNode(1L, NODE_REF, false)));
    }

    @Test
    void toleratesANodeWithoutDatabaseId() {
        assertTrue(tracker.consume(new WriteOutcomeTracker.WrittenNode(null, NODE_REF, false)));
    }

    @Test
    void clearsPendingOutcomesBeyondItsCapacity() {
        WriteOutcomeTracker small = new WriteOutcomeTracker(1);
        small.recordFailure(1L, null);

        small.recordFailure(2L, null);

        assertTrue(small.consume(new WriteOutcomeTracker.WrittenNode(1L, null, false)));
        assertFalse(small.consume(new WriteOutcomeTracker.WrittenNode(2L, null, false)));
    }

    @Test
    void extractsTheDocumentIdOfANodeReference() {
        assertEquals(UUID, WriteOutcomeTracker.documentId(NODE_REF));
        assertEquals(UUID, WriteOutcomeTracker.documentId(UUID));
        assertEquals("", WriteOutcomeTracker.documentId(null));
    }
}
