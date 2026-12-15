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
package fr.becpg.search.indexer.closure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

class ClosureQueryTest {

    private final ClosureQuery query = new ClosureQuery("workspace://SpacesStore", 2);

    @Test
    void rejectsAStoreWithoutProtocol() {
        assertThrows(IllegalArgumentException.class, () -> new ClosureQuery("SpacesStore", 10));
    }

    @Test
    void rejectsANonPositiveBatchSize() {
        assertThrows(IllegalArgumentException.class, () -> new ClosureQuery("workspace://SpacesStore", 0));
    }

    @Test
    void descendantsBindTheRootsTheKindsAndTheStore() {
        MapSqlParameterSource parameters = query.descendants(List.of(1L, 2L), ids());

        assertThat(parameters.getValue(ClosureQuery.PARAM_NODE_IDS)).isEqualTo(List.of(1L, 2L));
        assertThat(parameters.getValue(ClosureQuery.PARAM_ENTITY_LISTS)).isEqualTo(10L);
        assertThat(parameters.getValue(ClosureQuery.PARAM_KIND_IDS)).isEqualTo(List.of(20L, 21L, ClosureQNameIds.UNKNOWN));
        assertThat(parameters.getValue(ClosureQuery.PARAM_PROTOCOL)).isEqualTo("workspace");
        assertThat(parameters.getValue(ClosureQuery.PARAM_IDENTIFIER)).isEqualTo("SpacesStore");
    }

    @Test
    void ancestorsBindTheLimit() {
        assertThat(query.ancestors(List.of(1L), ids(), 42).getValue(ClosureQuery.PARAM_LIMIT)).isEqualTo(42);
    }

    @Test
    void referencesBindTheLineAssociationsAndTheSpecifications() {
        MapSqlParameterSource parameters = query.references(List.of(1L), ids());

        assertThat(parameters.getValue(ClosureQuery.PARAM_LINE_ASSOC_IDS)).isEqualTo(List.of(30L, 31L));
        assertThat(parameters.getValue(ClosureQuery.PARAM_PRODUCT_SPECIFICATIONS)).isEqualTo(32L);
    }

    @Test
    void dependentsBindTheLimit() {
        assertThat(query.dependents(List.of(1L), ids(), 7).getValue(ClosureQuery.PARAM_LIMIT)).isEqualTo(7);
    }

    @Test
    void nodesByUuidBindTheUuids() {
        assertThat(query.nodesByUuid(List.of("u1")).getValue(ClosureQuery.PARAM_UUIDS)).isEqualTo(List.of("u1"));
    }

    @Test
    void descendantsAreOneRecursiveQueryStoppingOnCycles() {
        assertThat(ClosureQuery.DESCENDANTS_SQL).startsWith("WITH RECURSIVE").contains("UNION DISTINCT")
                .contains("a.type_qname_id = c.kind_id");
    }

    @Test
    void ancestorsFollowEachKindByItself() {
        assertThat(ClosureQuery.ANCESTORS_SQL).startsWith("WITH RECURSIVE").contains("a.type_qname_id = p.kind_id")
                .contains("LIMIT :limit");
    }

    @Test
    void writesNodeReferencesOfTheStore() {
        assertThat(query.nodeRef("u1")).isEqualTo("workspace://SpacesStore/u1");
    }

    static ClosureQNameIds ids() {
        Map<ClosureKind, Long> kinds = new EnumMap<>(ClosureKind.class);
        kinds.put(ClosureKind.COMPO, 20L);
        kinds.put(ClosureKind.PACKAGING, 21L);
        kinds.put(ClosureKind.RESOURCE, ClosureQNameIds.UNKNOWN);
        return new ClosureQNameIds(10L, kinds, 30L, 31L, 32L);
    }
}
