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
package fr.becpg.search.indexer.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class LabelSourceTest {

    @Test
    void readsAnAssociationOfTheEntityLabelledByItsLocalNameByDefault() {
        LabelSource source = LabelSource.parse("bcpg:suppliers");

        assertThat(source.isDatalist()).isFalse();
        assertThat(source.entityField()).isEqualTo("bcpg%3Asuppliers");
        assertThat(source.label()).isEqualTo("suppliers");
    }

    @Test
    void readsTheRowsOfADataListWithTheirSortAndFilter() {
        LabelSource source = LabelSource.parse("dl_labelClaimList/bcpg:lclLabelClaim/label=claims/sort=bcpg:sort/when=bcpg:lclClaimValue=true");

        assertThat(source.isDatalist()).isTrue();
        assertThat(source.entityField()).isEqualTo("dl_labelClaimList");
        assertThat(source.assocField()).isEqualTo("bcpg%3AlclLabelClaim");
        assertThat(source.label()).isEqualTo("claims");
        assertThat(source.sortField()).isEqualTo("bcpg%3Asort");
        assertThat(source.whenField()).isEqualTo("bcpg%3AlclClaimValue");
        assertThat(source.whenValue()).isEqualTo("true");
    }

    @Test
    void refusesADataListWithoutAssociationOrAnOptionWithoutValue() {
        assertThatThrownBy(() -> LabelSource.parse("dl_ingList")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LabelSource.parse("bcpg:suppliers/label")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LabelSource.parse("dl_ingList/bcpg:ingListIng/when=x")).isInstanceOf(IllegalArgumentException.class);
    }
}
