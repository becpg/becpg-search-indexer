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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

class NodeAssociationQueryTest {

    private static final String SPACES_STORE = "workspace://SpacesStore";

    @Test
    void sqlJoinsTypeNamespaceAndTargetStore() {
        String sql = new NodeAssociationQuery(SPACES_STORE, 10).sql();

        assertThat(sql).contains("FROM alf_node_assoc a", "JOIN alf_qname q ON q.id = a.type_qname_id",
                "JOIN alf_namespace ns ON ns.id = q.ns_id", "JOIN alf_node t ON t.id = a.target_node_id",
                "JOIN alf_store s ON s.id = t.store_id", "a.source_node_id IN (:sourceIds)",
                "ORDER BY a.source_node_id, a.type_qname_id, a.assoc_index, a.id");
    }

    @Test
    void parametersBindIdsAndTargetStore() {
        MapSqlParameterSource parameters = new NodeAssociationQuery(SPACES_STORE, 10).parameters(List.of(1L, 2L));

        assertThat(parameters.getValue(NodeAssociationQuery.PARAM_SOURCE_IDS)).isEqualTo(List.of(1L, 2L));
        assertThat(parameters.getValue(NodeAssociationQuery.PARAM_PROTOCOL)).isEqualTo("workspace");
        assertThat(parameters.getValue(NodeAssociationQuery.PARAM_IDENTIFIER)).isEqualTo("SpacesStore");
    }

    @Test
    void partitionKeepsEachInListUnderTheBatchSize() {
        List<List<Long>> partitions = new NodeAssociationQuery(SPACES_STORE, 2).partition(List.of(1L, 2L, 3L, 4L, 5L));

        assertThat(partitions).containsExactly(List.of(1L, 2L), List.of(3L, 4L), List.of(5L));
    }

    @Test
    void partitionOfNoIdIsEmpty() {
        assertThat(new NodeAssociationQuery(SPACES_STORE, 2).partition(List.of())).isEmpty();
    }

    @Test
    void storeWithoutProtocolIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new NodeAssociationQuery("SpacesStore", 10));
    }

    @Test
    void nonPositiveBatchSizeIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new NodeAssociationQuery(SPACES_STORE, 0));
    }
}
