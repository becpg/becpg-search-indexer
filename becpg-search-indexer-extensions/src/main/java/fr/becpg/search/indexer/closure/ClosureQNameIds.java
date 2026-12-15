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
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The {@code alf_qname} ids the closure queries bind, resolved once per chunk.
 * <p>
 * A qname the repository never used has no row yet: it is bound as {@link #UNKNOWN}, which matches no row, so the queries stay valid before the first line of a kind is created.
 *
 * @param entityListsId the id of {@code bcpg:entityLists}
 * @param kindIds the id of the line association of each where-used kind
 * @param productListProductId the id of {@code bcpg:productListProduct}
 * @param specSourceItemId the id of {@code bcpg:psclSourceItem}
 * @param productSpecificationsId the id of {@code bcpg:productSpecifications}
 */
public record ClosureQNameIds(long entityListsId, Map<ClosureKind, Long> kindIds, long productListProductId,
        long specSourceItemId, long productSpecificationsId) {

    /** Id bound for a qname with no row: no row has it. */
    public static final long UNKNOWN = -1L;

    /**
     * @param idsByName the ids found, by {@code prefix:localName}
     * @return the ids of the closure queries, {@link #UNKNOWN} for the names not found
     */
    public static ClosureQNameIds of(Map<String, Long> idsByName) {
        Map<ClosureKind, Long> kindIds = new EnumMap<>(ClosureKind.class);
        for (ClosureKind kind : ClosureKind.values()) {
            kindIds.put(kind, idsByName.getOrDefault(kind.association(), UNKNOWN));
        }
        return new ClosureQNameIds(idsByName.getOrDefault(ClosureFields.ENTITY_LISTS, UNKNOWN), kindIds,
                idsByName.getOrDefault(ClosureFields.PRODUCT_LIST_PRODUCT, UNKNOWN),
                idsByName.getOrDefault(ClosureFields.SPEC_SOURCE_ITEM, UNKNOWN),
                idsByName.getOrDefault(ClosureFields.PRODUCT_SPECIFICATIONS, UNKNOWN));
    }

    /**
     * @return the ids of the where-used line associations, never empty
     */
    public List<Long> kindIdList() {
        return new ArrayList<>(kindIds.values());
    }

    /**
     * @return the ids of the collection and specification line associations
     */
    public List<Long> referenceLineIds() {
        return List.of(productListProductId, specSourceItemId);
    }

    /**
     * @param relationId a qname id read back from a closure row
     * @return the where-used kind of that association, if it is one
     */
    public Optional<ClosureKind> kindOf(long relationId) {
        for (Map.Entry<ClosureKind, Long> entry : kindIds.entrySet()) {
            if (entry.getValue() == relationId && relationId != UNKNOWN) {
                return Optional.of(entry.getKey());
            }
        }
        return Optional.empty();
    }
}
