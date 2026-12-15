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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

class DatalistLineQueryTest {

    private final DatalistLineQuery query = new DatalistLineQuery("workspace://SpacesStore", 50);

    @Test
    void entitiesBindTheNodesTheListFolderAndTheStore() {
        MapSqlParameterSource parameters = query.entities(List.of(1L), 5L);

        assertThat(parameters.getValue(DatalistLineQuery.PARAM_NODE_IDS)).isEqualTo(List.of(1L));
        assertThat(parameters.getValue(DatalistLineQuery.PARAM_ENTITY_LISTS)).isEqualTo(5L);
        assertThat(parameters.getValue(DatalistLineQuery.PARAM_PROTOCOL)).isEqualTo("workspace");
        assertThat(parameters.getValue(DatalistLineQuery.PARAM_IDENTIFIER)).isEqualTo("SpacesStore");
    }

    @Test
    void linesBindTheTypesAndTheFields() {
        MapSqlParameterSource parameters = query.lines(List.of(1L), 5L, List.of(2L), List.of(3L, 4L));

        assertThat(parameters.getValue(DatalistLineQuery.PARAM_TYPE_IDS)).isEqualTo(List.of(2L));
        assertThat(parameters.getValue(DatalistLineQuery.PARAM_FIELD_IDS)).isEqualTo(List.of(3L, 4L));
    }

    @Test
    void entitiesAreTheNodesWithAListFolderAndTheOwnersOfLines() {
        assertThat(DatalistLineQuery.ENTITIES_SQL).contains("WHERE ea.parent_node_id IN (:nodeIds)")
                .contains("WHERE ia.child_node_id IN (:nodeIds)").contains("UNION");
    }

    @Test
    void valuesAreReadOnlyForTheConfiguredFields() {
        assertThat(DatalistLineQuery.LINE_PROPERTIES_SQL).contains("p.qname_id IN (:fieldIds)").contains("i.type_qname_id IN (:typeIds)");
        assertThat(DatalistLineQuery.LINE_ASSOCIATIONS_SQL).contains("a.type_qname_id IN (:fieldIds)").contains("ORDER BY i.id");
    }

    @Test
    void archivedEntitiesAreLookedForInTheArchiveStore() {
        MapSqlParameterSource parameters = query.archivedEntities(List.of(1L), 5L);

        assertThat(parameters.getValue(DatalistLineQuery.PARAM_PROTOCOL)).isEqualTo("archive");
        assertThat(parameters.getValue(DatalistLineQuery.PARAM_IDENTIFIER)).isEqualTo("SpacesStore");
        assertThat(parameters.getValue(DatalistLineQuery.PARAM_NODE_IDS)).isEqualTo(List.of(1L));
    }

    @Test
    void nodesByUuidBindTheConfiguredStore() {
        MapSqlParameterSource parameters = query.nodesByUuid(List.of("u1"));

        assertThat(parameters.getValue(DatalistLineQuery.PARAM_UUIDS)).isEqualTo(List.of("u1"));
        assertThat(parameters.getValue(DatalistLineQuery.PARAM_PROTOCOL)).isEqualTo("workspace");
    }

    @Test
    void linesReadTheirUuidForTheLineReference() {
        assertThat(DatalistLineQuery.LINES_SQL).startsWith("SELECT ea.parent_node_id, i.id, i.type_qname_id, i.uuid\n");
        assertThat(query.nodeRef("u1")).isEqualTo("workspace://SpacesStore/u1");
    }

    @Test
    void rejectsAnInvalidStoreOrBatchSize() {
        assertThrows(IllegalArgumentException.class, () -> new DatalistLineQuery("SpacesStore", 1));
        assertThrows(IllegalArgumentException.class, () -> new DatalistLineQuery("workspace://SpacesStore", 0));
    }
}
