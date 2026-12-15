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
package fr.becpg.search.indexer.datalist;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import fr.becpg.search.indexer.closure.ClosureCascade;
import fr.becpg.search.indexer.closure.ClosureFields;
import fr.becpg.search.indexer.closure.ClosureQNameIds;
import fr.becpg.search.indexer.closure.ClosureReader;
import fr.becpg.search.indexer.closure.ClosureScope;
import fr.becpg.search.indexer.closure.EntityDocumentGateway;
import fr.becpg.search.indexer.closure.EntityDocumentWriter;
import fr.becpg.search.indexer.closure.EntityMappingRegistrar;
import fr.becpg.search.indexer.closure.EntityNode;

class EntityEnrichmentTest {

    private static final String INDEX = "alfresco";
    private static final EntityNode ENTITY = new EntityNode(7L, "u7");

    private final QNameIdResolver resolver = mock(QNameIdResolver.class);
    private final DatalistLineReader lineReader = mock(DatalistLineReader.class);
    private final ClosureReader closureReader = mock(ClosureReader.class);
    private final ClosureCascade cascade = mock(ClosureCascade.class);
    private final EntityMappingRegistrar registrar = mock(EntityMappingRegistrar.class);
    private final EntityDocumentGateway gateway = mock(EntityDocumentGateway.class);
    private final RemovedNodeHandler removals = mock(RemovedNodeHandler.class);

    @BeforeEach
    void mapsTheIndex() {
        when(registrar.ensureMapping(INDEX)).thenReturn(true);
        when(resolver.resolve(anyCollection())).thenReturn(new QNameIds(Map.of()));
        when(lineReader.requiredNames()).thenReturn(List.of("bcpg:nutList"));
    }

    @Test
    void refusedMappingWritesNothing() {
        when(registrar.ensureMapping(INDEX)).thenReturn(false);

        enrichment(true).enrich(EnrichmentRequest.ofNodes(Set.of(1L)));

        verifyNoInteractions(resolver, gateway);
    }

    @Test
    void nodesWithoutEntityWriteNothing() throws IOException {
        when(lineReader.entitiesOf(anyCollection(), any(QNameIds.class))).thenReturn(List.of());

        enrichment(true).enrich(EnrichmentRequest.ofNodes(Set.of(1L)));

        verify(gateway, never()).partialUpdate(any(String.class), anyMap());
    }

    @Test
    void writesTheDataListsAndTheClosuresOfTheEntities() throws IOException {
        when(lineReader.entitiesOf(anyCollection(), any(QNameIds.class))).thenReturn(List.of(ENTITY));
        when(lineReader.read(anyCollection(), any(QNameIds.class))).thenReturn(Map.of(7L, Map.of("dl_nutList", List.of())));
        when(closureReader.read(anyCollection(), eq(ClosureScope.ALL), any(ClosureQNameIds.class)))
                .thenReturn(Map.of(7L, Map.of(ClosureFields.COLLECTIONS, List.of("c"))));

        enrichment(true).enrich(EnrichmentRequest.ofNodes(Set.of(1L)));

        verify(gateway).partialUpdate(INDEX, Map.of("u7", Map.of("dl_nutList", List.of(), ClosureFields.COLLECTIONS, List.of("c"))));
    }

    @Test
    void cascadesTheEntitiesWhoseWhereUsedChanged() throws IOException {
        when(lineReader.entitiesOf(anyCollection(), any(QNameIds.class))).thenReturn(List.of(ENTITY));
        when(closureReader.read(anyCollection(), eq(ClosureScope.ALL), any(ClosureQNameIds.class)))
                .thenReturn(Map.of(7L, Map.of("becpg_wused_compo", List.of("new"))));
        when(gateway.readKeywordFields(eq(INDEX), anyCollection(), anyCollection()))
                .thenReturn(Map.of("u7", Map.of("becpg_wused_compo", List.of("old"))));

        enrichment(true).enrich(EnrichmentRequest.ofNodes(Set.of(1L)));

        verify(cascade).propagate(new ClosureCascade.CascadeRequest(INDEX, List.of(ENTITY), Set.of(7L),
                new QNameIds(Map.of()).closureIds()));
    }

    @Test
    void withoutClosuresNoPreviousValueIsRead() throws IOException {
        when(lineReader.entitiesOf(anyCollection(), any(QNameIds.class))).thenReturn(List.of(ENTITY));
        when(lineReader.read(anyCollection(), any(QNameIds.class))).thenReturn(Map.of(7L, Map.of("dl_nutList", List.of())));

        enrichment(false).enrich(EnrichmentRequest.ofNodes(Set.of(1L)));

        verify(gateway, never()).readKeywordFields(any(String.class), anyCollection(), anyCollection());
        verify(gateway).partialUpdate(INDEX, Map.of("u7", Map.of("dl_nutList", List.of())));
    }

    @Test
    void noNodeDoesNothing() {
        enrichment(true).enrich(EnrichmentRequest.ofNodes(Set.of()));

        verifyNoInteractions(registrar);
    }

    @Test
    void reEnrichesTheOwnersOfRemovedLinesAndPropagatesTheRemoval() {
        when(removals.ownersOfRemovedLines(INDEX, Set.of("l5"))).thenReturn(List.of(7L));
        when(lineReader.entitiesOf(anyCollection(), any(QNameIds.class))).thenReturn(List.of(ENTITY));

        enrichment(true).enrich(new EnrichmentRequest(Set.of(), Set.of(), Set.of("l5")));

        verify(lineReader).entitiesOf(eq(Set.of(7L)), any(QNameIds.class));
        verify(cascade).propagateRemoval(new ClosureCascade.RemovalRequest(INDEX, Set.of("l5"), List.of(ENTITY),
                new QNameIds(Map.of()).closureIds()));
    }

    @Test
    void clearsTheArchivedEntitiesAndRemovesThemFromTheClosures() {
        EntityNode archived = new EntityNode(30L, "u30");
        when(removals.archivedEntities(eq(Set.of(30L)), any(QNameIds.class))).thenReturn(List.of(archived));
        when(lineReader.entitiesOf(anyCollection(), any(QNameIds.class))).thenReturn(List.of());

        enrichment(true).enrich(new EnrichmentRequest(Set.of(), Set.of(30L), Set.of()));

        verify(removals).clear(INDEX, List.of(archived));
        verify(cascade).propagateRemoval(new ClosureCascade.RemovalRequest(INDEX, Set.of("u30"), List.of(),
                new QNameIds(Map.of()).closureIds()));
    }

    @Test
    void withoutRemovalNothingIsPropagated() {
        when(lineReader.entitiesOf(anyCollection(), any(QNameIds.class))).thenReturn(List.of());

        enrichment(true).enrich(EnrichmentRequest.ofNodes(Set.of(1L)));

        verify(cascade, never()).propagateRemoval(any(ClosureCascade.RemovalRequest.class));
    }

    private EntityEnrichment enrichment(boolean closures) {
        Optional<ClosureSupport> support = closures ? Optional.of(new ClosureSupport(closureReader, cascade)) : Optional.empty();
        EntityEnrichment.EnrichmentParts parts = new EntityEnrichment.EnrichmentParts(resolver, lineReader, support, registrar,
                gateway, new EntityDocumentWriter(gateway, 10), removals);
        return new EntityEnrichment(parts, () -> INDEX);
    }
}
