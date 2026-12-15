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

import java.util.Map;

import org.junit.jupiter.api.Test;

class ClosureQNameIdsTest {

    @Test
    void namesWithoutRowAreUnknown() {
        ClosureQNameIds ids = ClosureQNameIds.of(Map.of(ClosureFields.ENTITY_LISTS, 1L, "bcpg:compoListProduct", 2L));

        assertThat(ids.entityListsId()).isEqualTo(1L);
        assertThat(ids.kindIds()).containsEntry(ClosureKind.COMPO, 2L).containsEntry(ClosureKind.PACKAGING, ClosureQNameIds.UNKNOWN);
        assertThat(ids.productSpecificationsId()).isEqualTo(ClosureQNameIds.UNKNOWN);
    }

    @Test
    void findsTheKindOfAnAssociation() {
        ClosureQNameIds ids = ClosureQNameIds.of(Map.of("mpm:plResource", 5L));

        assertThat(ids.kindOf(5L)).contains(ClosureKind.RESOURCE);
        assertThat(ids.kindOf(6L)).isEmpty();
    }

    @Test
    void unknownIdIsNeverAKind() {
        assertThat(ClosureQNameIds.of(Map.of()).kindOf(ClosureQNameIds.UNKNOWN)).isEmpty();
    }

    @Test
    void requiredNamesCoverEveryKind() {
        assertThat(ClosureFields.requiredNames()).contains("bcpg:compoListProduct", "bcpg:packagingListProduct", "mpm:plResource",
                ClosureFields.ENTITY_LISTS, ClosureFields.PRODUCT_SPECIFICATIONS);
    }

    @Test
    void allFieldsFollowTheIndexContract() {
        assertThat(ClosureFields.allFields()).containsExactly("becpg_wused_compo", "becpg_wused_packaging", "becpg_wused_resource",
                "becpg_collections", "becpg_specs_respected", "becpg_specs_not_respected");
    }
}
