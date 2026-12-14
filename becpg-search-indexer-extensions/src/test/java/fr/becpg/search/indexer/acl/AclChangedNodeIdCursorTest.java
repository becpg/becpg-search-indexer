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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import fr.becpg.search.indexer.acl.AclChangeRepository.NodePageRequest;
import fr.becpg.search.indexer.acl.AclChangedNodeIdCursor.CursorPageSizes;

class AclChangedNodeIdCursorTest {

    private static final AclChangeWindow WINDOW = new AclChangeWindow(1000L, 2000L);
    private static final AclChangeSetRef FIRST_CHANGE_SET = new AclChangeSetRef(10L, 1100L);
    private static final AclChangeSetRef SECOND_CHANGE_SET = new AclChangeSetRef(11L, 1200L);
    private static final List<Long> STORES = List.of(6L);

    private AclChangeRepository repository;

    @BeforeEach
    void setUp() {
        repository = mock(AclChangeRepository.class);
    }

    @Test
    void folderAclSharedByManyNodesIsPagedByNodeId() {
        givenChangeSets(FIRST_CHANGE_SET);
        when(repository.findAclIdsByChangeSet(10L, 0L, 5)).thenReturn(List.of(100L));
        when(repository.findNodeIdsByAcl(new NodePageRequest(100L, STORES, 0L, 2))).thenReturn(List.of(1L, 2L));
        when(repository.findNodeIdsByAcl(new NodePageRequest(100L, STORES, 2L, 2))).thenReturn(List.of(3L, 4L));
        when(repository.findNodeIdsByAcl(new NodePageRequest(100L, STORES, 4L, 2))).thenReturn(List.of(5L));
        AclChangedNodeIdCursor cursor = newCursor(2, 5);

        assertEquals(List.of(List.of(1L, 2L), List.of(3L, 4L), List.of(5L)), drain(cursor));
    }

    @Test
    void smallAclsOfSeveralChangeSetsFillOnePage() {
        givenChangeSets(FIRST_CHANGE_SET, SECOND_CHANGE_SET);
        when(repository.findAclIdsByChangeSet(10L, 0L, 5)).thenReturn(List.of(100L, 101L));
        when(repository.findAclIdsByChangeSet(11L, 0L, 5)).thenReturn(List.of(200L));
        when(repository.findNodeIdsByAcl(new NodePageRequest(100L, STORES, 0L, 10))).thenReturn(List.of(1L));
        when(repository.findNodeIdsByAcl(new NodePageRequest(101L, STORES, 0L, 9))).thenReturn(List.of());
        when(repository.findNodeIdsByAcl(new NodePageRequest(200L, STORES, 0L, 9))).thenReturn(List.of(7L, 8L));
        AclChangedNodeIdCursor cursor = newCursor(10, 5);

        assertEquals(List.of(List.of(1L, 7L, 8L)), drain(cursor));
    }

    @Test
    void aclIdsOfOneChangeSetArePagedToo() {
        givenChangeSets(FIRST_CHANGE_SET);
        when(repository.findAclIdsByChangeSet(10L, 0L, 1)).thenReturn(List.of(100L));
        when(repository.findAclIdsByChangeSet(10L, 100L, 1)).thenReturn(List.of(101L));
        when(repository.findNodeIdsByAcl(new NodePageRequest(100L, STORES, 0L, 10))).thenReturn(List.of(1L));
        when(repository.findNodeIdsByAcl(new NodePageRequest(101L, STORES, 0L, 9))).thenReturn(List.of(2L));
        AclChangedNodeIdCursor cursor = newCursor(10, 1);

        assertEquals(List.of(List.of(1L, 2L)), drain(cursor));
        verify(repository).findAclIdsByChangeSet(10L, 101L, 1);
    }

    @Test
    void hasNextPageDoesNotSkipABufferedPage() {
        givenChangeSets(FIRST_CHANGE_SET);
        when(repository.findAclIdsByChangeSet(10L, 0L, 5)).thenReturn(List.of(100L));
        when(repository.findNodeIdsByAcl(new NodePageRequest(100L, STORES, 0L, 10))).thenReturn(List.of(1L));
        AclChangedNodeIdCursor cursor = newCursor(10, 5);

        assertTrue(cursor.hasNextPage());
        assertTrue(cursor.hasNextPage());
        assertEquals(List.of(1L), cursor.nextPage());
        verify(repository, times(1)).findNodeIdsByAcl(any());
    }

    @Test
    void windowWithoutChangeSetsHasNoPage() {
        givenChangeSets();
        AclChangedNodeIdCursor cursor = newCursor(10, 5);

        assertFalse(cursor.hasNextPage());
        assertThrows(NoSuchElementException.class, cursor::nextPage);
    }

    @Test
    void noIndexedStoreMeansNoQuery() {
        AclChangeSetCursor changeSets = new AclChangeSetCursor(repository, WINDOW, Set.of(), 10, changeSet -> { });
        AclChangedNodeIdCursor cursor = new AclChangedNodeIdCursor(repository, changeSets, List.of(), new CursorPageSizes(10, 5));

        assertFalse(cursor.hasNextPage());
        verify(repository, never()).findChangeSets(any(), any(), anyInt());
    }

    @Test
    void pageSizesMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new CursorPageSizes(0, 1));
        assertThrows(IllegalArgumentException.class, () -> new CursorPageSizes(1, 0));
    }

    private void givenChangeSets(AclChangeSetRef... changeSets) {
        when(repository.findChangeSets(WINDOW, new AclChangeSetRef(0L, WINDOW.fromEpochMs()), 10)).thenReturn(List.of(changeSets));
    }

    private AclChangedNodeIdCursor newCursor(int nodePageSize, int aclPageSize) {
        AclChangeSetCursor changeSets = new AclChangeSetCursor(repository, WINDOW, Set.of(), 10, changeSet -> { });
        return new AclChangedNodeIdCursor(repository, changeSets, STORES, new CursorPageSizes(nodePageSize, aclPageSize));
    }

    private static List<List<Long>> drain(AclChangedNodeIdCursor cursor) {
        List<List<Long>> pages = new ArrayList<>();
        while (cursor.hasNextPage()) {
            pages.add(cursor.nextPage());
        }
        return pages;
    }
}
