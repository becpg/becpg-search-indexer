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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import fr.becpg.search.indexer.closure.ClosureFields;
import fr.becpg.search.indexer.closure.EntityDocumentGateway;
import fr.becpg.search.indexer.closure.EntityDocumentWriter;
import fr.becpg.search.indexer.closure.EntityNode;

class RemovedNodeHandlerTest {

    private static final String INDEX = "alfresco";

    private final DatalistModel model = new DatalistModelParser().parse(List.of("bcpg:ingList bcpg:ingListIng assoc",
            "bcpg:nutList bcpg:nutListNut assoc"));
    private final DatalistLineReader lineReader = mock(DatalistLineReader.class);
    private final EntityDocumentGateway gateway = mock(EntityDocumentGateway.class);

    @Test
    void settingsLookAtTheLineReferenceOfEveryList() {
        RemovedNodeHandler.RemovalSettings settings = RemovedNodeHandler.RemovalSettings.of(model, false, false);

        assertThat(settings.lineIdPaths()).containsExactly("dl_ingList.LINE_ID", "dl_nutList.LINE_ID");
    }

    @Test
    void archivedEntityLosesItsListsClosuresAndVector() {
        Map<String, Object> cleared = RemovedNodeHandler.RemovalSettings.of(model, true, true).clearedFields();

        assertThat(cleared).contains(entry("dl_ingList", List.of()), entry("dl_nutList", List.of()),
                entry(ClosureFields.COLLECTIONS, List.of()), entry("becpg_wused_compo", List.of()), entry("emb", null),
                entry("emb_aspects", null), entry("emb_model", null), entry("emb_hash", null));
        assertThat(cleared).hasSize(2 + ClosureFields.allFields().size() + 4);
    }

    @Test
    void withoutClosuresNorVectorsOnlyTheListsAreCleared() {
        assertThat(RemovedNodeHandler.RemovalSettings.of(model, false, false).clearedFields()).containsOnlyKeys("dl_ingList",
                "dl_nutList");
    }

    @Test
    void clearingIsOnePartialUpdateOfTheArchivedDocuments() throws IOException {
        handler(RemovedNodeHandler.RemovalSettings.of(model, true, true)).clear(INDEX, List.of(new EntityNode(7L, "u7")));

        ArgumentCaptor<Map<String, Map<String, Object>>> documents = documentsCaptor();
        verify(gateway).partialUpdate(eq(INDEX), documents.capture());
        assertThat(documents.getValue()).containsOnlyKeys("u7");
        Map<String, Object> fields = documents.getValue().get("u7");
        assertThat(fields).containsEntry("dl_ingList", List.of()).containsEntry(ClosureFields.SPECS_RESPECTED, List.of())
                .containsEntry("emb", null);
    }

    @Test
    void noArchivedEntityWritesNothing() throws IOException {
        handler(RemovedNodeHandler.RemovalSettings.of(model, true, false)).clear(INDEX, List.of());

        verify(gateway, never()).partialUpdate(any(String.class), anyMap());
    }

    @Test
    void findsTheOwnersOfTheRemovedLinesWithOneNestedSearch() throws IOException {
        when(lineReader.nodeRef(any(String.class))).thenAnswer(invocation -> "workspace://SpacesStore/" + invocation.getArgument(0));
        when(gateway.findByNestedValues(eq(INDEX), anyCollection(), anyCollection(), anyInt())).thenReturn(List.of("u7", "l2"));
        when(lineReader.nodeIdsByUuid(List.of("u7"))).thenReturn(List.of(7L));

        List<Long> owners = handler(RemovedNodeHandler.RemovalSettings.of(model, false, false)).ownersOfRemovedLines(INDEX,
                List.of("l1", "l2"));

        assertThat(owners).containsExactly(7L);
        verify(gateway).findByNestedValues(INDEX, List.of("dl_ingList.LINE_ID", "dl_nutList.LINE_ID"),
                List.of("workspace://SpacesStore/l1", "workspace://SpacesStore/l2"), 2);
    }

    @Test
    void noRemovedNodeOrNoListSearchesNothing() {
        handler(RemovedNodeHandler.RemovalSettings.of(model, false, false)).ownersOfRemovedLines(INDEX, List.of());
        handler(RemovedNodeHandler.RemovalSettings.of(DatalistModel.empty(), true, false)).ownersOfRemovedLines(INDEX,
                List.of("l1"));

        verifyNoInteractions(gateway);
    }

    @Test
    void unreachableSearchEngineFailsTheLookup() throws IOException {
        when(gateway.findByNestedValues(any(String.class), anyCollection(), anyCollection(), anyInt()))
                .thenThrow(new IOException("down"));

        assertThrows(UncheckedIOException.class, () -> handler(RemovedNodeHandler.RemovalSettings.of(model, false, false))
                .ownersOfRemovedLines(INDEX, List.of("l1")));
    }

    @Test
    void archivedEntitiesAreReadOnlyForArchivedNodes() {
        QNameIds ids = new QNameIds(Map.of());
        RemovedNodeHandler handler = handler(RemovedNodeHandler.RemovalSettings.of(model, false, false));

        assertThat(handler.archivedEntities(Set.of(), ids)).isEmpty();
        verifyNoInteractions(lineReader);
        when(lineReader.archivedEntitiesOf(Set.of(3L), ids)).thenReturn(List.of(new EntityNode(3L, "u3")));
        assertThat(handler.archivedEntities(Set.of(3L), ids)).containsExactly(new EntityNode(3L, "u3"));
    }

    @Test
    void clearedFieldsKeepTheirNullValues() {
        Map<String, Object> withNull = new HashMap<>();
        withNull.put("emb", null);

        RemovedNodeHandler.RemovalSettings settings = new RemovedNodeHandler.RemovalSettings(new ArrayList<>(), withNull);

        assertThat(settings.clearedFields()).containsEntry("emb", null);
    }

    private RemovedNodeHandler handler(RemovedNodeHandler.RemovalSettings settings) {
        return new RemovedNodeHandler(lineReader, gateway, new EntityDocumentWriter(gateway, 10), settings);
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static ArgumentCaptor<Map<String, Map<String, Object>>> documentsCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(Map.class);
    }
}
