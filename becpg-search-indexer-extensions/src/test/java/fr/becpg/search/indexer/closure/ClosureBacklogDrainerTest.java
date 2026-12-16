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
package fr.becpg.search.indexer.closure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.function.Predicate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;

class ClosureBacklogDrainerTest {

    private static final String INDEX = "alfresco";
    private static final String OTHER_INDEX = "other";
    private static final String FIELD = "becpg_wused_compo";
    private static final int BATCH_SIZE = 50;
    private static final EntityNode FIRST = new EntityNode(1L, "u1");
    private static final EntityNode SECOND = new EntityNode(2L, "u2");
    private static final EntityNode GONE = new EntityNode(3L, "u3");

    private final ClosureBacklog backlog = mock(ClosureBacklog.class);
    private final ClosureReader reader = mock(ClosureReader.class);
    private final EntityDocumentGateway gateway = mock(EntityDocumentGateway.class);
    private Predicate<String> mappingReady = index -> true;

    @BeforeEach
    void readsOneValuePerEntity() {
        when(reader.read(anyCollection(), any(ClosureScope.class), any(ClosureQNameIds.class))).thenAnswer(invocation -> {
            Map<Long, Map<String, List<String>>> values = new HashMap<>();
            for (Object id : (Collection<?>) invocation.getArgument(0)) {
                values.put((Long) id, Map.of(FIELD, List.of("v" + id)));
            }
            return values;
        });
        when(reader.nodesByUuid(anyCollection())).thenAnswer(invocation -> {
            List<EntityNode> live = new ArrayList<>();
            for (Object uuid : (Collection<?>) invocation.getArgument(0)) {
                if (!GONE.uuid().equals(uuid)) {
                    live.add(new EntityNode(Long.parseLong(((String) uuid).substring(1)), (String) uuid));
                }
            }
            return live;
        });
    }

    @Test
    void recomputesEachScopeOfTheOldestEntriesThenRemovesThem() throws IOException {
        List<ClosureBacklog.Entry> entries = List.of(entry(FIRST, ClosureScope.WHERE_USED), entry(SECOND, ClosureScope.ALL),
                entry(SECOND, ClosureScope.WHERE_USED));
        when(backlog.next(INDEX, BATCH_SIZE)).thenReturn(entries);

        assertThat(drainer().drain()).isEqualTo(3);

        verify(reader).read(List.of(1L, 2L), ClosureScope.WHERE_USED, ClosureQueryTest.ids());
        verify(reader).read(List.of(2L), ClosureScope.ALL, ClosureQueryTest.ids());
        verify(gateway).partialUpdate(INDEX, Map.of("u1", Map.of(FIELD, List.of("v1")), "u2", Map.of(FIELD, List.of("v2"))));
        verify(gateway).partialUpdate(INDEX, Map.of("u2", Map.of(FIELD, List.of("v2"))));
        verify(backlog).remove(List.of(entries.get(0), entries.get(2), entries.get(1)));
    }

    @Test
    void groupsByIndexAndScopeInOrderOfTheOldestEntry() {
        ClosureBacklog.Entry first = entry(FIRST, ClosureScope.REFERENCES);
        ClosureBacklog.Entry other = new ClosureBacklog.Entry(OTHER_INDEX, ClosureScope.REFERENCES, SECOND, 2L,
                ClosureBacklog.Version.NONE);
        ClosureBacklog.Entry second = entry(SECOND, ClosureScope.REFERENCES);

        assertThat(ClosureBacklogDrainer.groupByIndexAndScope(List.of(first, other, second)).values())
                .containsExactly(List.of(first, second), List.of(other));
    }

    @Test
    void nodesGoneFromTheDatabaseAreRemovedWithoutWrite() throws IOException {
        List<ClosureBacklog.Entry> entries = List.of(entry(GONE, ClosureScope.ALL));
        when(backlog.next(INDEX, BATCH_SIZE)).thenReturn(entries);

        assertThat(drainer().drain()).isEqualTo(1);

        verify(gateway, never()).partialUpdate(anyString(), anyMap());
        verify(backlog).remove(entries);
    }

    @Test
    void transientWriteFailureKeepsTheEntries() throws IOException {
        when(backlog.next(INDEX, BATCH_SIZE)).thenReturn(List.of(entry(FIRST, ClosureScope.ALL)));
        doThrow(new IOException("429")).when(gateway).partialUpdate(anyString(), anyMap());

        assertThat(drainer().drain()).isZero();

        verify(backlog).remove(List.of());
    }

    @Test
    void transientDatabaseFailureKeepsTheEntriesOfTheFailedGroupAndTheNextOnes() throws IOException {
        ClosureBacklog.Entry done = entry(FIRST, ClosureScope.WHERE_USED);
        ClosureBacklog.Entry failed = entry(SECOND, ClosureScope.REFERENCES);
        when(backlog.next(INDEX, BATCH_SIZE)).thenReturn(List.of(done, failed));
        when(reader.read(eq(List.of(2L)), eq(ClosureScope.REFERENCES), any(ClosureQNameIds.class)))
                .thenThrow(new QueryTimeoutException("timeout"));

        assertThat(drainer().drain()).isEqualTo(1);

        verify(backlog).remove(List.of(done));
    }

    @Test
    void unreadableBacklogDrainsNothing() throws IOException {
        when(backlog.next(anyString(), anyInt())).thenThrow(new IOException("down"));

        assertThat(drainer().drain()).isZero();

        verify(backlog, never()).remove(anyCollection());
    }

    @Test
    void unmappedIndexKeepsTheEntries() throws IOException {
        when(backlog.next(INDEX, BATCH_SIZE)).thenReturn(List.of(entry(FIRST, ClosureScope.ALL)));
        mappingReady = index -> false;

        assertThat(drainer().drain()).isZero();

        verify(gateway, never()).partialUpdate(anyString(), anyMap());
        verify(backlog, never()).remove(anyCollection());
    }

    @Test
    void reportsTheSizeOfTheBacklogOfItsIndex() throws IOException {
        when(backlog.size(INDEX)).thenReturn(90_000L);

        assertThat(drainer().backlog()).isEqualTo(OptionalLong.of(90_000L));
    }

    private ClosureBacklogDrainer drainer() {
        ClosureBacklogDrainer.DrainParts parts = new ClosureBacklogDrainer.DrainParts(backlog, reader,
                new EntityDocumentWriter(gateway, 10), ClosureQueryTest::ids, mappingReady);
        return new ClosureBacklogDrainer(parts, () -> INDEX,
                new ClosureBacklogDrainer.DrainSettings(BATCH_SIZE, Duration.ofSeconds(30)));
    }

    private static ClosureBacklog.Entry entry(EntityNode node, ClosureScope scope) {
        return new ClosureBacklog.Entry(INDEX, scope, node, node.id(), ClosureBacklog.Version.NONE);
    }
}
