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
import org.opensearch.client.opensearch._types.mapping.NestedProperty;
import org.opensearch.client.opensearch._types.mapping.Property;

import fr.becpg.search.indexer.closure.ClosureFields;

class EntityMappingBuilderTest {

    private final DatalistModel model = new DatalistModelParser().parse(List.of("bcpg:ingList bcpg:ingListIng assoc",
            "bcpg:ingList bcpg:ingListQtyPerc double", "bcpg:ingList bcpg:ingListComments mltext"));

    @Test
    void mapsOneNestedFieldPerListType() {
        Map<String, Property> properties = new EntityMappingBuilder().build(model, false);

        assertThat(properties).containsOnlyKeys("dl_ingList");
        NestedProperty nested = properties.get("dl_ingList").nested();
        assertThat(nested.properties()).containsOnlyKeys(DatalistType.LINE_ID_FIELD, "bcpg%3AingListIng", "bcpg%3AingListQtyPerc",
                "bcpg%3AingListComments");
        assertThat(nested.properties().get(DatalistType.LINE_ID_FIELD).isKeyword()).isTrue();
        assertThat(nested.properties().get("bcpg%3AingListIng").isKeyword()).isTrue();
        assertThat(nested.properties().get("bcpg%3AingListQtyPerc").isDouble()).isTrue();
    }

    @Test
    void textsAreKeywordsWithAnAnalysedSubField() {
        Property text = EntityMappingBuilder.propertyOf(DatalistFieldKind.MLTEXT);

        assertThat(text.keyword().ignoreAbove()).isEqualTo(EntityMappingBuilder.IGNORE_ABOVE);
        assertThat(text.keyword().fields().get(EntityMappingBuilder.TEXT_SUB_FIELD).text().analyzer()).isEqualTo("standard");
    }

    @Test
    void scalarKindsKeepTheirType() {
        assertThat(EntityMappingBuilder.propertyOf(DatalistFieldKind.LONG).isLong()).isTrue();
        assertThat(EntityMappingBuilder.propertyOf(DatalistFieldKind.BOOLEAN).isBoolean()).isTrue();
        assertThat(EntityMappingBuilder.propertyOf(DatalistFieldKind.DATE).isDate()).isTrue();
        assertThat(EntityMappingBuilder.propertyOf(DatalistFieldKind.NODEREF).isKeyword()).isTrue();
    }

    @Test
    void closuresAreKeywordFields() {
        Map<String, Property> properties = new EntityMappingBuilder().build(DatalistModel.empty(), true);

        assertThat(properties).containsOnlyKeys(ClosureFields.allFields());
        assertThat(properties.values()).allMatch(Property::isKeyword);
    }
}
