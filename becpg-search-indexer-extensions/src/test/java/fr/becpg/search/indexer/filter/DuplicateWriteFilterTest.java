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
package fr.becpg.search.indexer.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.database.connector.model.QName;

class DuplicateWriteFilterTest {

    private static final long DB_ID = 42L;
    private static final long COMMIT_TIME = 1_700_000_000_000L;
    private static final String CONTENT_URI = "http://www.alfresco.org/model/content/1.0";

    private final WrittenNodeCache cache = new WrittenNodeCache(10);
    private final FixedScope scope = new FixedScope();
    private final DuplicateWriteFilter filter = new DuplicateWriteFilter(cache, scope);

    @Test
    void dropsANodeAlreadyWrittenWithTheSameCommitTime() {
        cache.recordWritten(DB_ID, COMMIT_TIME);

        assertNull(filter.process(node(COMMIT_TIME, QName.newTransientInstance(CONTENT_URI, "content"))));
        assertEquals(1L, filter.droppedCount());
    }

    @Test
    void keepsANodeChangedSinceItWasWritten() {
        cache.recordWritten(DB_ID, COMMIT_TIME);
        AlfrescoNode node = node(COMMIT_TIME + 1, QName.newTransientInstance(CONTENT_URI, "content"));

        assertSame(node, filter.process(node));
    }

    @Test
    void alwaysKeepsADelete() {
        cache.recordWritten(DB_ID, COMMIT_TIME);
        AlfrescoNode node = node(COMMIT_TIME, QName.NODE_DELETED_MARKER);

        assertSame(node, filter.process(node));
    }

    @Test
    void alwaysKeepsAnArchivedNode() {
        cache.recordWritten(DB_ID, COMMIT_TIME);
        AlfrescoNode node = node(COMMIT_TIME, QName.newTransientInstance(CONTENT_URI, "content"));
        node.setProtocol(DuplicateWriteFilter.ARCHIVE_PROTOCOL);

        assertSame(node, filter.process(node));
    }

    @Test
    void keepsEveryNodeOutsideTheDeduplicatedStep() {
        cache.recordWritten(DB_ID, COMMIT_TIME);
        scope.deduplicating = false;
        AlfrescoNode node = node(COMMIT_TIME, QName.newTransientInstance(CONTENT_URI, "content"));

        assertSame(node, filter.process(node));
    }

    private static AlfrescoNode node(long commitTime, QName type) {
        AlfrescoNode node = new AlfrescoNode();
        node.setId(DB_ID);
        node.setTimestamp(commitTime);
        node.setType(type);
        node.setProtocol("workspace");
        return node;
    }

    private static final class FixedScope implements DeduplicationScope {

        private boolean deduplicating = true;

        @Override
        public boolean isRecording() {
            return true;
        }

        @Override
        public boolean isDeduplicating() {
            return deduplicating;
        }
    }
}
