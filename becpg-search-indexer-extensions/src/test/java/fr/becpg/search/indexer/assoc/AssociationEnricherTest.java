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
package fr.becpg.search.indexer.assoc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.Serializable;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.alfresco.reindexing.model.ReindexingEvent;
import org.alfresco.repo.event.v1.model.EventData;
import org.alfresco.repo.event.v1.model.EventType;
import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.RepoEvent;

class AssociationEnricherTest {

    private static final String SUPPLIERS = "bcpg:suppliers";
    private static final String CLIENTS = "bcpg:clients";
    private static final String NODE_A = "workspace://SpacesStore/a";
    private static final String NODE_B = "workspace://SpacesStore/b";
    private static final String TARGET = "workspace://SpacesStore/t1";

    private NodeAssociationReader reader;
    private AssociationValueAssembler assembler;
    private AssociationMappingRegistrar registrar;
    private StaleAssociationCleaner cleaner;

    @BeforeEach
    void setUp() {
        reader = mock(NodeAssociationReader.class);
        assembler = mock(AssociationValueAssembler.class);
        registrar = mock(AssociationMappingRegistrar.class);
        cleaner = mock(StaleAssociationCleaner.class);
        when(reader.read(anyCollection())).thenReturn(List.of());
        when(assembler.assemble(List.of())).thenReturn(Map.of(1L, Map.of(SUPPLIERS, List.of(TARGET), CLIENTS, List.of(TARGET))));
        when(registrar.ensureFields(anyCollection())).thenReturn(Set.of(SUPPLIERS));
        when(cleaner.findStaleFields(anyMap())).thenReturn(Map.of());
    }

    @Test
    void addsMappedAssociationsAsProperties() {
        EnrichedChunk chunk = enricher(true).enrich(List.of(event(1L, NODE_A, EventType.NODE_CREATED, "cm:content")));

        Map<String, Serializable> properties = propertiesOf(chunk.events().get(0));
        assertThat(properties).containsEntry(SUPPLIERS, (Serializable) List.of(TARGET)).containsEntry("cm:title", "title");
        assertThat(properties).doesNotContainKey(CLIENTS);
    }

    @Test
    void keepsPathAndDatabaseIdOfTheEnrichedEvent() {
        EnrichedChunk chunk = enricher(true).enrich(List.of(event(1L, NODE_A, EventType.NODE_UPDATED, "cm:content")));

        assertThat(chunk.events().get(0).getNodeDbId()).isEqualTo(1L);
    }

    @Test
    void leavesDeletedNodesUntouched() {
        ReindexingEvent tombstone = event(1L, NODE_A, EventType.NODE_DELETED, "sys:deleted");

        EnrichedChunk chunk = enricher(true).enrich(List.of(tombstone));

        assertThat(chunk.events()).containsExactly(tombstone);
        verifyNoInteractions(reader);
    }

    @Test
    void removesTheAssociationFieldsOfArchivedDocuments() {
        Map<String, Set<String>> stale = Map.of(NODE_A, Set.of("bcpg%3Asuppliers"));
        when(cleaner.findStaleFields(Map.of(NODE_A, Set.of()))).thenReturn(stale);
        ReindexingEvent archive = archiveEvent(1L, NODE_A);

        EnrichedChunk chunk = enricher(true).enrich(List.of(archive));

        assertThat(chunk.events()).containsExactly(archive);
        assertThat(chunk.staleFields()).isEqualTo(stale);
        verifyNoInteractions(reader);
    }

    @Test
    void archiveEventIsRecognised() {
        assertThat(AssociationEnricher.isArchive(archiveEvent(1L, NODE_A))).isTrue();
        assertThat(AssociationEnricher.isArchive(event(1L, NODE_A, EventType.NODE_DELETED, "sys:deleted"))).isFalse();
    }

    @Test
    void recordsCurrentNamesOfEveryEligibleDocumentForStaleDetection() {
        Map<String, Set<String>> stale = Map.of(NODE_B, Set.of("bcpg%3Asuppliers"));
        when(cleaner.findStaleFields(Map.of(NODE_A, Set.of(SUPPLIERS), NODE_B, Set.of()))).thenReturn(stale);

        EnrichedChunk chunk = enricher(true).enrich(List.of(event(1L, NODE_A, EventType.NODE_CREATED, "cm:content"),
                event(2L, NODE_B, EventType.NODE_CREATED, "cm:content")));

        assertThat(chunk.staleFields()).isEqualTo(stale);
    }

    @Test
    void skipsStaleDetectionWhenDisabled() {
        EnrichedChunk chunk = enricher(false).enrich(List.of(event(1L, NODE_A, EventType.NODE_CREATED, "cm:content")));

        assertThat(chunk.staleFields()).isEmpty();
        verify(cleaner, never()).findStaleFields(anyMap());
    }

    @Test
    void acceptedFieldsDropsUnmappedNames() {
        Map<String, Serializable> fields = AssociationEnricher.acceptedFields(
                Map.of(SUPPLIERS, List.of(TARGET), CLIENTS, List.of(TARGET)), Set.of(CLIENTS));

        assertThat(fields).containsOnlyKeys(CLIENTS);
    }

    @Test
    void eventWithoutDatabaseIdIsNotEligible() {
        assertThat(AssociationEnricher.isEligible(event(null, NODE_A, EventType.NODE_CREATED, "cm:content"))).isFalse();
    }

    private AssociationEnricher enricher(boolean clearStaleFields) {
        return new AssociationEnricher(reader, assembler, registrar, cleaner, clearStaleFields);
    }

    private static Map<String, Serializable> propertiesOf(ReindexingEvent event) {
        return event.getRepoEvent().getData().getResource().getProperties();
    }

    private static ReindexingEvent archiveEvent(Long nodeDbId, String nodeRef) {
        NodeResource resource = NodeResource.builder().setId(nodeRef).setNodeType("cm:content")
                .setProperties(new HashMap<>(Map.of("cm:title", "title"))).setIsPermanentlyDeleted(false).build();
        RepoEvent<EventData<NodeResource>> repoEvent = RepoEvent.<EventData<NodeResource>> builder()
                .setData(EventData.<NodeResource> builder().setResource(resource).build())
                .setType(EventType.NODE_DELETED.getType())
                .setId("reindex")
                .setTime(ZonedDateTime.now())
                .build();
        return ReindexingEvent.builder().withRepoEvent(repoEvent).withNodeDbId(nodeDbId).build();
    }

    private static ReindexingEvent event(Long nodeDbId, String nodeRef, EventType type, String nodeType) {
        Map<String, Serializable> properties = new HashMap<>();
        properties.put("cm:title", "title");
        NodeResource resource = NodeResource.builder().setId(nodeRef).setNodeType(nodeType).setProperties(properties).build();
        RepoEvent<EventData<NodeResource>> repoEvent = RepoEvent.<EventData<NodeResource>> builder()
                .setData(EventData.<NodeResource> builder().setResource(resource).build())
                .setType(type.getType())
                .setId("reindex")
                .setTime(ZonedDateTime.now())
                .build();
        return ReindexingEvent.builder().withRepoEvent(repoEvent).withNodeDbId(nodeDbId).build();
    }
}
