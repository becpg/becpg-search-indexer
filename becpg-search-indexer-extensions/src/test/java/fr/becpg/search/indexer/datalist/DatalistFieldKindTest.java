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

import org.junit.jupiter.api.Test;

class DatalistFieldKindTest {

    @Test
    void readsTheKindCaseInsensitively() {
        assertThat(DatalistFieldKind.fromToken("mltext")).contains(DatalistFieldKind.MLTEXT);
        assertThat(DatalistFieldKind.fromToken("blob")).isEmpty();
    }

    @Test
    void convertsNumbersToTheFieldType() {
        assertThat(DatalistFieldKind.LONG.convert(3.7d)).contains(3L);
        assertThat(DatalistFieldKind.DOUBLE.convert(2L)).contains(2.0d);
        assertThat(DatalistFieldKind.DOUBLE.convert("1.5")).contains(1.5d);
    }

    @Test
    void dropsValuesThatDoNotFit() {
        assertThat(DatalistFieldKind.LONG.convert("abc")).isEmpty();
        assertThat(DatalistFieldKind.DOUBLE.convert(Double.NaN)).isEmpty();
        assertThat(DatalistFieldKind.BOOLEAN.convert("maybe")).isEmpty();
        assertThat(DatalistFieldKind.TEXT.convert("")).isEmpty();
        assertThat(DatalistFieldKind.TEXT.convert(null)).isEmpty();
    }

    @Test
    void convertsBooleansAndKeepsTexts() {
        assertThat(DatalistFieldKind.BOOLEAN.convert("TRUE")).contains(true);
        assertThat(DatalistFieldKind.BOOLEAN.convert(false)).contains(false);
        assertThat(DatalistFieldKind.DATE.convert("2027-01-14T00:00:00.000Z")).contains("2027-01-14T00:00:00.000Z");
        assertThat(DatalistFieldKind.KEYWORD.convert(12L)).contains("12");
    }

    @Test
    void onlyTextsGetAnAnalysedSubField() {
        assertThat(DatalistFieldKind.TEXT.hasTextSubField()).isTrue();
        assertThat(DatalistFieldKind.MLTEXT.hasTextSubField()).isTrue();
        assertThat(DatalistFieldKind.NODEREF.hasTextSubField()).isFalse();
        assertThat(DatalistFieldKind.ASSOC.isKeyword()).isTrue();
        assertThat(DatalistFieldKind.LONG.isKeyword()).isFalse();
    }
}
