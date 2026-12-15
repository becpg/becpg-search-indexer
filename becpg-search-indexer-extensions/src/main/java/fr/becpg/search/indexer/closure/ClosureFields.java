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

import java.util.ArrayList;
import java.util.List;

/**
 * Names of the pre-computed closure fields of an entity document and of the model names the closures are read from.
 */
public final class ClosureFields {

    /** Collections ({@code bcpg:productCollection}) whose product list holds the entity. */
    public static final String COLLECTIONS = "becpg_collections";

    /** Specifications assigned to the entity ({@code bcpg:productSpecifications}) that do not list it as non-compatible. */
    public static final String SPECS_RESPECTED = "becpg_specs_respected";

    /** Specifications whose {@code bcpg:productSpecCompatibilityList} lists the entity as non-compatible. */
    public static final String SPECS_NOT_RESPECTED = "becpg_specs_not_respected";

    /** Child association from an entity to its data list folder. */
    public static final String ENTITY_LISTS = "bcpg:entityLists";

    /** Line association of a collection product list ({@code bcpg:productList}). */
    public static final String PRODUCT_LIST_PRODUCT = "bcpg:productListProduct";

    /** Line association of a specification compatibility list ({@code bcpg:productSpecCompatibilityList}). */
    public static final String SPEC_SOURCE_ITEM = "bcpg:psclSourceItem";

    /** Peer association from a product to its specifications. */
    public static final String PRODUCT_SPECIFICATIONS = "bcpg:productSpecifications";

    private ClosureFields() {
    }

    /**
     * @return the where-used fields, in kind order
     */
    public static List<String> whereUsedFields() {
        List<String> fields = new ArrayList<>();
        for (ClosureKind kind : ClosureKind.values()) {
            fields.add(kind.fieldName());
        }
        return fields;
    }

    /**
     * @return the collection and specification fields
     */
    public static List<String> referenceFields() {
        return List.of(COLLECTIONS, SPECS_RESPECTED, SPECS_NOT_RESPECTED);
    }

    /**
     * @return every closure field
     */
    public static List<String> allFields() {
        List<String> fields = whereUsedFields();
        fields.addAll(referenceFields());
        return fields;
    }

    /**
     * @return the {@code prefix:localName} of every model name the closure queries need
     */
    public static List<String> requiredNames() {
        List<String> names = new ArrayList<>(List.of(ENTITY_LISTS, PRODUCT_LIST_PRODUCT, SPEC_SOURCE_ITEM,
                PRODUCT_SPECIFICATIONS));
        for (ClosureKind kind : ClosureKind.values()) {
            names.add(kind.association());
        }
        return names;
    }
}
