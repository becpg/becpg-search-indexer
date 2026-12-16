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

import java.io.StringReader;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.json.Json;
import jakarta.json.JsonObject;

import org.junit.jupiter.api.Test;

class EntityLabelEnricherTest {

    private static final String INDEX = "alfresco";
    private static final String PECTIN = "workspace://SpacesStore/pectin";
    private static final String SUGAR = "workspace://SpacesStore/sugar";

    private final Map<String, JsonObject> documents = new HashMap<>();
    private final LabelSourceGateway gateway = new LabelSourceGateway() {

        @Override
        public Map<String, JsonObject> readSources(String index, Collection<String> ids, Collection<String> includes) {
            Map<String, JsonObject> found = new HashMap<>();
            for (String id : ids) {
                if (documents.containsKey(id)) {
                    found.put(id, documents.get(id));
                }
            }
            return found;
        }

        @Override
        public void scanIds(String index, Collection<String> types, int pageSize, PageConsumer consumer) {
            throw new UnsupportedOperationException();
        }
    };

    private final EntityLabelEnricher enricher = new EntityLabelEnricher(gateway, new EntityLabelEnricher.Settings(
            List.of(LabelSource.parse("bcpg:productHierarchy1/label=family"),
                    LabelSource.parse("dl_ingList/bcpg:ingListIng/label=ingredients/sort=bcpg:ingListQtyPerc"),
                    LabelSource.parse("dl_labelClaimList/bcpg:lclLabelClaim/label=claims/when=bcpg:lclClaimValue=true")),
            List.of("bcpg:legalName", "bcpg:lkvValue", "cm:name"), "bcpg:ingTypeV2", "cm:description", 15, 20));

    private static JsonObject json(String text) {
        return Json.createReader(new StringReader(text.replace('\'', '"'))).readObject();
    }

    @Test
    void addsTheLabelsOfTheHierarchyTheIngredientsByQuantityWithTheirFunctionAndTheClaimsHeld() throws Exception {
        documents.put("rm", json("{'bcpg%3AproductHierarchy1': 'family-1', 'dl_ingList': ["
                + "{'bcpg%3AingListIng': '" + SUGAR + "', 'bcpg%3AingListQtyPerc': 20.0},"
                + "{'bcpg%3AingListIng': '" + PECTIN + "', 'bcpg%3AingListQtyPerc': 80.0}],"
                + "'dl_labelClaimList': [{'bcpg%3AlclLabelClaim': 'workspace://SpacesStore/vegan', 'bcpg%3AlclClaimValue': 'true'},"
                + "{'bcpg%3AlclLabelClaim': 'workspace://SpacesStore/organic', 'bcpg%3AlclClaimValue': 'false'}]}"));
        documents.put("family-1", json("{'bcpg%3AlkvValue': 'Texturants'}"));
        documents.put("pectin", json("{'bcpg%3AlegalName': 'Pectin', 'bcpg%3AingTypeV2': 'thickener',"
                + " 'cm%3Adescription': 'A polysaccharide extracted from citrus peel'}"));
        documents.put("sugar", json("{'bcpg%3AlegalName': 'Sugar', 'cm%3Adescription': 'sugar'}"));
        documents.put("thickener", json("{'bcpg%3AlegalName': 'thickener'}"));
        documents.put("vegan", json("{'cm%3Aname': 'Vegan'}"));
        documents.put("organic", json("{'cm%3Aname': 'Organic'}"));

        Map<String, String> lines = enricher.enrich(INDEX, List.of("rm"));

        assertThat(lines.get("rm")).isEqualTo("family: Texturants\n"
                + "ingredients: Pectin (thickener) - A polysaccharide ext; Sugar\n"
                + "claims: Vegan\n"
                + "functions: thickener");
    }

    @Test
    void addsNothingWhenNoTargetHasALabel() throws Exception {
        documents.put("rm", json("{'bcpg%3AproductHierarchy1': 'missing'}"));

        assertThat(enricher.enrich(INDEX, List.of("rm"))).isEmpty();
        assertThat(enricher.referencedIds(documents.get("rm"))).isEqualTo(Set.of("missing"));
    }
}
