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

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class NestedLineAssemblerTest {

    static final long ING_LIST = 1L;
    static final long NUT_LIST = 2L;
    static final long ING = 10L;
    static final long QTY = 11L;
    static final long FLAGS = 12L;
    static final long NUT = 20L;

    private final DatalistModel model = new DatalistModelParser().parse(List.of("bcpg:ingList bcpg:ingListIng assoc",
            "bcpg:ingList bcpg:ingListQtyPerc double", "bcpg:ingList bcpg:ingListFlags text", "bcpg:nutList bcpg:nutListNut assoc"));
    private final QNameIds ids = new QNameIds(Map.of("bcpg:ingList", ING_LIST, "bcpg:nutList", NUT_LIST, "bcpg:ingListIng", ING,
            "bcpg:ingListQtyPerc", QTY, "bcpg:ingListFlags", FLAGS, "bcpg:nutListNut", NUT));

    @Test
    void everyListIsPresentAndEmptyWithoutLine() {
        Map<Long, Map<String, Object>> fields = assembler(10).assemble(List.of(7L), ids, List.of(), List.of());

        assertThat(fields.get(7L)).containsEntry("dl_ingList", List.of()).containsEntry("dl_nutList", List.of());
    }

    @Test
    void oneValueIsAScalarAndSeveralAreAnArray() {
        List<LineValue> values = List.of(new LineValue(100L, ING, "ref-ing"), new LineValue(100L, QTY, 12.5d),
                new LineValue(100L, FLAGS, "a"), new LineValue(100L, FLAGS, "b"));

        Map<Long, Map<String, Object>> fields = assembler(10).assemble(List.of(7L), ids, List.of(new LineRow(7L, 100L, ING_LIST, "ref-100")),
                values);

        assertThat(fields.get(7L).get("dl_ingList")).isEqualTo(List.of(Map.of(DatalistType.LINE_ID_FIELD, "ref-100",
                "bcpg%3AingListIng", "ref-ing", "bcpg%3AingListQtyPerc", 12.5d, "bcpg%3AingListFlags", List.of("a", "b"))));
    }

    @Test
    void ignoresAFieldThatTheListTypeDoesNotHave() {
        List<LineValue> values = List.of(new LineValue(100L, NUT, "ref-nut"), new LineValue(100L, ING, "ref-ing"));

        Map<Long, Map<String, Object>> fields = assembler(10).assemble(List.of(7L), ids, List.of(new LineRow(7L, 100L, ING_LIST, "ref-100")),
                values);

        assertThat(fields.get(7L).get("dl_ingList")).isEqualTo(List.of(Map.of(DatalistType.LINE_ID_FIELD, "ref-100",
                "bcpg%3AingListIng", "ref-ing")));
    }

    @Test
    void skipsALineWithoutConfiguredValue() {
        Map<Long, Map<String, Object>> fields = assembler(10).assemble(List.of(7L), ids, List.of(new LineRow(7L, 100L, NUT_LIST, "ref-100")),
                List.of());

        assertThat(fields.get(7L).get("dl_nutList")).isEqualTo(List.of());
    }

    @Test
    void keepsAtMostTheConfiguredLinesPerEntity() {
        List<LineRow> lines = List.of(new LineRow(7L, 100L, NUT_LIST, "ref-100"), new LineRow(7L, 101L, NUT_LIST, "ref-101"), new LineRow(7L, 102L, NUT_LIST, "ref-102"));
        List<LineValue> values = List.of(new LineValue(100L, NUT, "a"), new LineValue(101L, NUT, "b"), new LineValue(102L, NUT, "c"));

        Map<Long, Map<String, Object>> fields = assembler(2).assemble(List.of(7L), ids, lines, values);

        assertThat((List<?>) fields.get(7L).get("dl_nutList")).hasSize(2);
    }

    @Test
    void ignoresLinesOfAnotherEntityOrType() {
        List<LineRow> lines = List.of(new LineRow(8L, 100L, NUT_LIST, "ref-100"), new LineRow(7L, 101L, 99L, "ref-101"));

        Map<Long, Map<String, Object>> fields = assembler(10).assemble(List.of(7L), ids, lines,
                List.of(new LineValue(101L, NUT, "a")));

        assertThat(fields).containsOnlyKeys(7L);
        assertThat(fields.get(7L).get("dl_nutList")).isEqualTo(List.of());
    }

    @Test
    void theLineReferenceComesFirstInTheElement() {
        Map<Long, Map<String, Object>> fields = assembler(10).assemble(List.of(7L), ids,
                List.of(new LineRow(7L, 100L, NUT_LIST, "workspace://SpacesStore/l1")), List.of(new LineValue(100L, NUT, "a")));

        Map<?, ?> element = (Map<?, ?>) ((List<?>) fields.get(7L).get("dl_nutList")).get(0);
        assertThat(element.keySet().iterator().next()).isEqualTo(DatalistType.LINE_ID_FIELD);
        assertThat(element.get(DatalistType.LINE_ID_FIELD)).isEqualTo("workspace://SpacesStore/l1");
    }

    private NestedLineAssembler assembler(int maxLines) {
        return new NestedLineAssembler(model, maxLines);
    }
}
