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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WrittenNodeCacheTest {

    private static final long COMMIT_TIME = 1_700_000_000_000L;

    @Test
    void knowsTheWrittenStateAndAnyOlderOne() {
        WrittenNodeCache cache = new WrittenNodeCache(10);

        cache.recordWritten(1L, COMMIT_TIME);

        assertTrue(cache.isWritten(1L, COMMIT_TIME));
        assertTrue(cache.isWritten(1L, COMMIT_TIME - 1));
    }

    @Test
    void doesNotKnowANewerStateOrAnotherNode() {
        WrittenNodeCache cache = new WrittenNodeCache(10);

        cache.recordWritten(1L, COMMIT_TIME);

        assertFalse(cache.isWritten(1L, COMMIT_TIME + 1));
        assertFalse(cache.isWritten(2L, COMMIT_TIME));
    }

    @Test
    void neverGoesBackToAnOlderState() {
        WrittenNodeCache cache = new WrittenNodeCache(10);

        cache.recordWritten(1L, COMMIT_TIME);
        cache.recordWritten(1L, COMMIT_TIME - 5);

        assertTrue(cache.isWritten(1L, COMMIT_TIME));
    }

    @Test
    void evictsTheLeastRecentlyUsedNode() {
        WrittenNodeCache cache = new WrittenNodeCache(2);
        cache.recordWritten(1L, COMMIT_TIME);
        cache.recordWritten(2L, COMMIT_TIME);
        cache.isWritten(1L, COMMIT_TIME);

        cache.recordWritten(3L, COMMIT_TIME);

        assertEquals(2, cache.size());
        assertTrue(cache.isWritten(1L, COMMIT_TIME));
        assertFalse(cache.isWritten(2L, COMMIT_TIME));
    }

    @Test
    void refusesAnEmptyCapacity() {
        assertThrows(IllegalArgumentException.class, () -> new WrittenNodeCache(0));
    }
}
