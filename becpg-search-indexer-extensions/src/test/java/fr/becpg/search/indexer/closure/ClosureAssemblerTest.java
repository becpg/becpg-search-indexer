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

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ClosureAssemblerTest {

    private final ClosureAssembler assembler = new ClosureAssembler();
    private final ClosureQNameIds ids = ClosureQueryTest.ids();

    @Test
    void everyFieldOfTheScopeIsPresentAndEmptyWithoutRow() {
        Map<Long, Map<String, List<String>>> values = assembler.assemble(List.of(1L), ClosureScope.ALL, ids, List.of());

        assertThat(values.get(1L)).containsOnlyKeys(ClosureFields.allFields());
        assertThat(values.get(1L).values()).allMatch(List::isEmpty);
    }

    @Test
    void groupsWhereUsedValuesByKind() {
        List<ClosureRow> rows = List.of(new ClosureRow(1L, 20L, "ref-a"), new ClosureRow(1L, 21L, "ref-b"),
                new ClosureRow(1L, 20L, "ref-a"));

        Map<String, List<String>> values = assembler.assemble(List.of(1L), ClosureScope.WHERE_USED, ids, rows).get(1L);

        assertThat(values).containsEntry("becpg_wused_compo", List.of("ref-a")).containsEntry("becpg_wused_packaging",
                List.of("ref-b"));
        assertThat(values).doesNotContainKey(ClosureFields.COLLECTIONS);
    }

    @Test
    void respectedSpecificationsExcludeTheNonCompatibleOnes() {
        List<ClosureRow> rows = List.of(new ClosureRow(1L, 32L, "spec-a"), new ClosureRow(1L, 32L, "spec-b"),
                new ClosureRow(1L, 31L, "spec-b"), new ClosureRow(1L, 30L, "collection"));

        Map<String, List<String>> values = assembler.assemble(List.of(1L), ClosureScope.REFERENCES, ids, rows).get(1L);

        assertThat(values).containsEntry(ClosureFields.SPECS_RESPECTED, List.of("spec-a"))
                .containsEntry(ClosureFields.SPECS_NOT_RESPECTED, List.of("spec-b"))
                .containsEntry(ClosureFields.COLLECTIONS, List.of("collection"));
    }

    @Test
    void ignoresRowsOfOtherScopesAndOtherNodes() {
        List<ClosureRow> rows = List.of(new ClosureRow(1L, 30L, "collection"), new ClosureRow(2L, 20L, "other"),
                new ClosureRow(1L, 99L, "unknown"));

        Map<Long, Map<String, List<String>>> values = assembler.assemble(List.of(1L), ClosureScope.WHERE_USED, ids, rows);

        assertThat(values).containsOnlyKeys(1L);
        assertThat(values.get(1L).values()).allMatch(List::isEmpty);
    }
}
