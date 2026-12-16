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
package fr.becpg.search.indexer.datalist;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import fr.becpg.search.indexer.closure.EntityNode;

class WhereUsedChangeDetectorTest {

    private static final EntityNode ENTITY = new EntityNode(1L, "u1");
    private static final String COMPO = "becpg_wused_compo";

    @Test
    void differentComponentsAreAChange() {
        assertThat(WhereUsedChangeDetector.changedEntities(List.of(ENTITY), written(List.of("a", "b")),
                Map.of("u1", Map.of(COMPO, List.of("a"))))).containsExactly(1L);
    }

    @Test
    void sameComponentsInAnotherOrderAreNoChange() {
        assertThat(WhereUsedChangeDetector.changedEntities(List.of(ENTITY), written(List.of("a", "b")),
                Map.of("u1", Map.of(COMPO, List.of("b", "a"))))).isEmpty();
    }

    @Test
    void aDocumentNeverEnrichedIsNoChange() {
        assertThat(WhereUsedChangeDetector.changedEntities(List.of(ENTITY), written(List.of("a")), Map.of("u1", Map.of())))
                .isEmpty();
        assertThat(WhereUsedChangeDetector.changedEntities(List.of(ENTITY), written(List.of("a")), Map.of())).isEmpty();
    }

    @Test
    void emptiedClosureIsAChange() {
        assertThat(WhereUsedChangeDetector.changedEntities(List.of(ENTITY), written(List.of()),
                Map.of("u1", Map.of(COMPO, List.of("a"))))).containsExactly(1L);
    }

    private static Map<Long, Map<String, Object>> written(List<String> components) {
        return Map.of(1L, Map.of(COMPO, components));
    }
}
