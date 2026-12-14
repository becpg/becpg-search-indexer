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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AclChangeSetCursorTest {

    private static final AclChangeWindow WINDOW = new AclChangeWindow(1000L, 2000L);

    private AclChangeRepository repository;
    private final List<AclChangeSetRef> visited = new ArrayList<>();

    @BeforeEach
    void setUp() {
        repository = mock(AclChangeRepository.class);
    }

    @Test
    void walksPagesWithTheLastRowAsKeyset() {
        AclChangeSetRef first = new AclChangeSetRef(1L, 1000L);
        AclChangeSetRef second = new AclChangeSetRef(2L, 1100L);
        AclChangeSetRef third = new AclChangeSetRef(3L, 1100L);
        when(repository.findChangeSets(WINDOW, new AclChangeSetRef(0L, 1000L), 2)).thenReturn(List.of(first, second));
        when(repository.findChangeSets(WINDOW, second, 2)).thenReturn(List.of(third));
        AclChangeSetCursor cursor = new AclChangeSetCursor(repository, WINDOW, Set.of(), 2, visited::add);

        assertEquals(List.of(first, second, third), drain(cursor));
        assertEquals(List.of(first, second, third), visited);
    }

    @Test
    void skipsChangeSetsAlreadyProcessed() {
        AclChangeSetRef processed = new AclChangeSetRef(1L, 1000L);
        AclChangeSetRef fresh = new AclChangeSetRef(2L, 1500L);
        when(repository.findChangeSets(WINDOW, new AclChangeSetRef(0L, 1000L), 10)).thenReturn(List.of(processed, fresh));
        AclChangeSetCursor cursor = new AclChangeSetCursor(repository, WINDOW, Set.of(1L), 10, visited::add);

        assertEquals(List.of(fresh), drain(cursor));
        assertEquals(List.of(fresh), visited);
    }

    @Test
    void fullPageOfExcludedChangeSetsStillReadsTheNextPage() {
        AclChangeSetRef processed = new AclChangeSetRef(1L, 1000L);
        AclChangeSetRef fresh = new AclChangeSetRef(2L, 1500L);
        when(repository.findChangeSets(WINDOW, new AclChangeSetRef(0L, 1000L), 1)).thenReturn(List.of(processed));
        when(repository.findChangeSets(WINDOW, processed, 1)).thenReturn(List.of(fresh));
        when(repository.findChangeSets(WINDOW, fresh, 1)).thenReturn(List.of());
        AclChangeSetCursor cursor = new AclChangeSetCursor(repository, WINDOW, Set.of(1L), 1, visited::add);

        assertEquals(List.of(fresh), drain(cursor));
        verify(repository).findChangeSets(WINDOW, fresh, 1);
    }

    @Test
    void emptyWindowEndsAtOnce() {
        when(repository.findChangeSets(WINDOW, new AclChangeSetRef(0L, 1000L), 10)).thenReturn(List.of());
        AclChangeSetCursor cursor = new AclChangeSetCursor(repository, WINDOW, Set.of(), 10, visited::add);

        assertTrue(cursor.next().isEmpty());
        assertTrue(cursor.next().isEmpty());
    }

    @Test
    void rejectsANonPositivePageSize() {
        assertThrows(IllegalArgumentException.class, () -> new AclChangeSetCursor(repository, WINDOW, Set.of(), 0, visited::add));
    }

    private static List<AclChangeSetRef> drain(AclChangeSetCursor cursor) {
        List<AclChangeSetRef> changeSets = new ArrayList<>();
        Optional<AclChangeSetRef> next = cursor.next();
        while (next.isPresent()) {
            changeSets.add(next.get());
            next = cursor.next();
        }
        return changeSets;
    }
}
