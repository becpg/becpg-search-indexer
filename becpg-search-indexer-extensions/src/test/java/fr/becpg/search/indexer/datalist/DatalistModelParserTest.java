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

class DatalistModelParserTest {

    private final DatalistModelParser parser = new DatalistModelParser();

    @Test
    void groupsTheFieldsByListType() {
        DatalistModel model = parser.parse(List.of("bcpg:ingList bcpg:ingListIng assoc", "bcpg:ingList bcpg:ingListQtyPerc double",
                "survey:surveyList survey:slComment text"));

        assertThat(model.typeNames()).containsExactly("bcpg:ingList", "survey:surveyList");
        assertThat(model.type("bcpg:ingList").orElseThrow().fieldName()).isEqualTo("dl_ingList");
        assertThat(model.type("survey:surveyList").orElseThrow().fieldName()).isEqualTo("dl_surveyList");
        assertThat(model.fieldNames(true)).containsExactly("bcpg:ingListIng");
        assertThat(model.fieldNames(false)).containsExactly("bcpg:ingListQtyPerc", "survey:slComment");
    }

    @Test
    void findsAFieldOfAListType() {
        DatalistModel model = parser.parse(List.of("bcpg:ingList bcpg:ingListIng assoc"));

        assertThat(model.field("bcpg:ingList", "bcpg:ingListIng")).contains(new DatalistField("bcpg:ingListIng",
                DatalistFieldKind.ASSOC));
        assertThat(model.field("bcpg:nutList", "bcpg:ingListIng")).isEmpty();
        assertThat(model.field("bcpg:ingList", "bcpg:sort")).isEmpty();
    }

    @Test
    void rejectsAMalformedLine() {
        assertThrows(IllegalArgumentException.class, () -> parser.parse(List.of("bcpg:ingList bcpg:ingListIng")));
    }

    @Test
    void rejectsAnUnknownKind() {
        assertThrows(IllegalArgumentException.class, () -> parser.parse(List.of("bcpg:ingList bcpg:ingListIng blob")));
    }

    @Test
    void rejectsTwoListTypesSharingANestedField() {
        assertThrows(IllegalArgumentException.class,
                () -> parser.parse(List.of("bcpg:labelingList a:b text", "pack:labelingList c:d text")));
    }

    @Test
    void noLocationGivesAnEmptyModel() {
        assertThat(parser.read("").isEmpty()).isTrue();
    }

    @Test
    void unreadableFileStopsTheIndexer() {
        assertThrows(IllegalStateException.class, () -> parser.read("/nonexistent/becpg-datalist-fields.txt"));
    }

    @Test
    void encodesTheFieldNameLikeTheUpstreamProperties() {
        assertThat(new DatalistField("bcpg:ingListIng", DatalistFieldKind.ASSOC).encodedName()).isEqualTo("bcpg%3AingListIng");
    }
}
