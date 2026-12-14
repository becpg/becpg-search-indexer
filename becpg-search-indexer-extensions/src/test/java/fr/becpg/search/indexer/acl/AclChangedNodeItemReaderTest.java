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

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.infrastructure.item.ExecutionContext;

import org.alfresco.database.connector.AlfrescoMetadataRepository;
import org.alfresco.database.connector.NodeParams;
import org.alfresco.database.connector.model.AlfrescoNode;

class AclChangedNodeItemReaderTest {

    private AlfrescoMetadataRepository metadataRepository;
    private AclChangedNodeIdCursor cursor;
    private AclChangedNodeItemReader reader;

    @BeforeEach
    void setUp() {
        metadataRepository = mock(AlfrescoMetadataRepository.class);
        cursor = mock(AclChangedNodeIdCursor.class);
        reader = new AclChangedNodeItemReader(metadataRepository, cursor);
        reader.setPageSize(2);
        reader.open(new ExecutionContext());
    }

    @Test
    void readsTheCursorIdsThroughTheConnectorIncludingArchivedNodes() throws Exception {
        AlfrescoNode node = nodeWithId(1L);
        when(cursor.hasNextPage()).thenReturn(true, true, false);
        when(cursor.nextPage()).thenReturn(List.of(1L, 2L));
        when(metadataRepository.getAlfrescoNodes(NodeParams.searchByIds(Set.of(1L, 2L)).withArchive(true))).thenReturn(List.of(node));

        assertSame(node, reader.read());
        assertNull(reader.read());
    }

    @Test
    void pageOfDeletedNodesDoesNotEndTheReader() throws Exception {
        AlfrescoNode node = nodeWithId(3L);
        when(cursor.hasNextPage()).thenReturn(true, true, true, true, false);
        when(cursor.nextPage()).thenReturn(List.of(1L, 2L), List.of(3L));
        when(metadataRepository.getAlfrescoNodes(NodeParams.searchByIds(Set.of(1L, 2L)).withArchive(true))).thenReturn(List.of());
        when(metadataRepository.getAlfrescoNodes(NodeParams.searchByIds(Set.of(3L)).withArchive(true))).thenReturn(List.of(node));

        assertSame(node, reader.read());
        assertNull(reader.read());
    }

    @Test
    void failedPageFailsTheStepSoTheWindowIsRetried() {
        when(cursor.hasNextPage()).thenReturn(true);
        when(cursor.nextPage()).thenReturn(List.of(1L));
        when(metadataRepository.getAlfrescoNodes(any())).thenThrow(new IllegalStateException("database down"));

        assertThrows(IllegalStateException.class, reader::read);
    }

    @Test
    void readAfterAFailedPageNeverMovesOnToTheNextPage() {
        when(cursor.hasNextPage()).thenReturn(true);
        when(cursor.nextPage()).thenReturn(List.of(1L), List.of(2L));
        when(metadataRepository.getAlfrescoNodes(NodeParams.searchByIds(Set.of(1L)).withArchive(true)))
                .thenThrow(new IllegalStateException("database down"));
        when(metadataRepository.getAlfrescoNodes(NodeParams.searchByIds(Set.of(2L)).withArchive(true)))
                .thenReturn(List.of(nodeWithId(2L)));

        assertThrows(IllegalStateException.class, reader::read);
        assertThrows(AclTrackingException.class, reader::read);
    }

    private static AlfrescoNode nodeWithId(long id) {
        AlfrescoNode node = new AlfrescoNode();
        node.setId(id);
        return node;
    }
}
