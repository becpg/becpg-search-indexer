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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ClosureCascadeTest {

    private static final String INDEX = "alfresco";
    private static final EntityNode WRITTEN = new EntityNode(1L, "u1");
    private static final EntityNode ANCESTOR = new EntityNode(2L, "u2");
    private static final EntityNode PRODUCT = new EntityNode(3L, "u3");
    private static final int LOOKUP_LIMIT = 1_000;

    private final ClosureReader reader = mock(ClosureReader.class);
    private final EntityDocumentGateway gateway = mock(EntityDocumentGateway.class);
    private final ClosureBacklog backlog = mock(ClosureBacklog.class);

    @BeforeEach
    void readsEmptyClosures() {
        when(reader.read(anyCollection(), any(ClosureScope.class), any(ClosureQNameIds.class)))
                .thenAnswer(invocation -> Map.of(2L, Map.of("becpg_wused_compo", List.of("x")), 3L,
                        Map.of(ClosureFields.COLLECTIONS, List.of("y"))));
        when(reader.nodeRef(any(String.class))).thenAnswer(invocation -> "workspace://SpacesStore/" + invocation.getArgument(0));
    }

    @Test
    void unchangedWhereUsedLooksForNoAncestor() {
        cascade(10).propagate(request(Set.of()));

        verify(reader, never()).ancestors(anyCollection(), any(ClosureQNameIds.class), anyInt());
    }

    @Test
    void changedWhereUsedRewritesTheAncestorsButNotTheWrittenEntities() throws IOException {
        when(reader.ancestors(eq(Set.of(1L)), any(ClosureQNameIds.class), anyInt())).thenReturn(List.of(WRITTEN, ANCESTOR));

        cascade(10).propagate(request(Set.of(1L)));

        verify(reader).read(List.of(2L), ClosureScope.WHERE_USED, ClosureQueryTest.ids());
        verify(gateway).partialUpdate(INDEX, Map.of("u2", Map.of("becpg_wused_compo", List.of("x"))));
    }

    @Test
    void productsStillReferencingAWrittenEntityAreRewritten() throws IOException {
        when(gateway.findReferencing(eq(INDEX), eq(ClosureFields.referenceFields()), eq(List.of("workspace://SpacesStore/u1")),
                anyInt())).thenReturn(List.of("u3"));
        when(reader.nodesByUuid(List.of("u3"))).thenReturn(List.of(PRODUCT));

        cascade(10).propagate(request(Set.of()));

        verify(reader).read(List.of(3L), ClosureScope.REFERENCES, ClosureQueryTest.ids());
        verify(gateway).partialUpdate(INDEX, Map.of("u3", Map.of(ClosureFields.COLLECTIONS, List.of("y"))));
    }

    @Test
    void exhaustedBudgetStillLooksUpAndQueuesEverything() throws IOException {
        when(reader.ancestors(anyCollection(), any(ClosureQNameIds.class), anyInt())).thenReturn(List.of(ANCESTOR));
        when(reader.dependents(anyCollection(), any(ClosureQNameIds.class), anyInt())).thenReturn(List.of(PRODUCT));

        cascade(0).propagate(request(Set.of(1L)));

        verify(gateway, never()).partialUpdate(any(String.class), anyMap());
        verify(backlog).add(INDEX, ClosureScope.WHERE_USED, List.of(ANCESTOR));
        verify(backlog).add(INDEX, ClosureScope.REFERENCES, List.of(PRODUCT));
    }

    @Test
    void candidatesRefusedByTheBudgetAreQueuedNotDropped() throws IOException {
        EntityNode other = new EntityNode(4L, "u4");
        when(reader.ancestors(eq(Set.of(1L)), any(ClosureQNameIds.class), anyInt())).thenReturn(List.of(ANCESTOR, other));

        cascade(1).propagate(request(Set.of(1L)));

        verify(gateway).partialUpdate(INDEX, Map.of("u2", Map.of("becpg_wused_compo", List.of("x"))));
        verify(backlog).add(INDEX, ClosureScope.WHERE_USED, List.of(other));
    }

    @Test
    void nothingIsQueuedWithinTheBudget() throws IOException {
        when(reader.ancestors(eq(Set.of(1L)), any(ClosureQNameIds.class), anyInt())).thenReturn(List.of(ANCESTOR));

        cascade(10).propagate(request(Set.of(1L)));

        verify(backlog, never()).add(any(String.class), any(ClosureScope.class), anyCollection());
    }

    @Test
    void unreachableBacklogFailsTheChunk() throws IOException {
        when(reader.ancestors(eq(Set.of(1L)), any(ClosureQNameIds.class), anyInt())).thenReturn(List.of(ANCESTOR));
        doThrow(new IOException("down")).when(backlog).add(any(String.class), any(ClosureScope.class), anyCollection());
        ClosureCascade cascade = cascade(0);
        ClosureCascade.CascadeRequest request = request(Set.of(1L));

        assertThrows(UncheckedIOException.class, () -> cascade.propagate(request));
    }

    @Test
    void lookupLimitIsTheBacklogLimitPlusTheWrittenEntities() {
        ArgumentCaptor<Integer> limit = ArgumentCaptor.forClass(Integer.class);
        when(reader.dependents(anyCollection(), any(ClosureQNameIds.class), limit.capture())).thenReturn(List.of());

        cascade(5).propagate(request(Set.of()));

        assertThat(limit.getValue()).isEqualTo(LOOKUP_LIMIT + 1);
    }

    @Test
    void entitiesStillHoldingARemovedNodeGetAllTheirClosuresRecomputed() throws IOException {
        when(gateway.findReferencing(eq(INDEX), eq(ClosureFields.allFields()), eq(List.of("workspace://SpacesStore/gone")),
                anyInt())).thenReturn(List.of("u2", "gone"));
        when(reader.nodesByUuid(List.of("u2"))).thenReturn(List.of(ANCESTOR));

        cascade(10).propagateRemoval(removal(Set.of("gone")));

        verify(reader).read(List.of(2L), ClosureScope.ALL, ClosureQueryTest.ids());
        verify(gateway).partialUpdate(INDEX, Map.of("u2", Map.of("becpg_wused_compo", List.of("x"))));
    }

    @Test
    void removalSkipsTheEntitiesWrittenByTheChunk() throws IOException {
        when(gateway.findReferencing(eq(INDEX), anyCollection(), anyCollection(), anyInt())).thenReturn(List.of("u1"));
        when(reader.nodesByUuid(List.of("u1"))).thenReturn(List.of(WRITTEN));

        cascade(10).propagateRemoval(removal(Set.of("gone")));

        verify(gateway, never()).partialUpdate(any(String.class), anyMap());
    }

    @Test
    void removalWithoutRemovedNodeSearchesNothing() throws IOException {
        cascade(10).propagateRemoval(removal(Set.of()));

        verify(gateway, never()).findReferencing(any(String.class), anyCollection(), anyCollection(), anyInt());
    }

    @Test
    void removalWithoutBudgetStillSearchesAndQueuesEveryClosure() throws IOException {
        when(gateway.findReferencing(eq(INDEX), eq(ClosureFields.allFields()), anyCollection(), eq(LOOKUP_LIMIT + 1)))
                .thenReturn(List.of("u2"));
        when(reader.nodesByUuid(List.of("u2"))).thenReturn(List.of(ANCESTOR));

        cascade(0).propagateRemoval(removal(Set.of("gone")));

        verify(backlog).add(INDEX, ClosureScope.ALL, List.of(ANCESTOR));
        verify(gateway, never()).partialUpdate(any(String.class), anyMap());
    }

    private ClosureCascade cascade(int limit) {
        ClosureCascade.CascadeParts parts = new ClosureCascade.CascadeParts(reader, gateway,
                new EntityDocumentWriter(gateway, 10), backlog);
        return new ClosureCascade(parts, new CascadeBudget(limit), LOOKUP_LIMIT);
    }

    private static ClosureCascade.RemovalRequest removal(Set<String> removedUuids) {
        return new ClosureCascade.RemovalRequest(INDEX, removedUuids, List.of(WRITTEN), ClosureQueryTest.ids());
    }

    private static ClosureCascade.CascadeRequest request(Set<Long> changed) {
        return new ClosureCascade.CascadeRequest(INDEX, List.of(WRITTEN), changed, ClosureQueryTest.ids());
    }
}
