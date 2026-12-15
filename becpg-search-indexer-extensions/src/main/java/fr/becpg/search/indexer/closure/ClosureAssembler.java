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
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Turns closure rows into the field values of each entity document.
 * <p>
 * Every field of the scope is present for every entity, empty when nothing was found, so that a partial update clears a value the entity no longer has. A specification is respected when it is assigned to the product and its compatibility list does not name the product.
 */
public class ClosureAssembler {

    /**
     * @param nodeIds the entities written
     * @param scope the fields computed
     * @param ids the qname ids of the chunk
     * @param rows the descendant and reference rows read for these entities
     * @return the field values by entity id, in field order
     */
    public Map<Long, Map<String, List<String>>> assemble(Collection<Long> nodeIds, ClosureScope scope, ClosureQNameIds ids,
            List<ClosureRow> rows) {
        Map<Long, Map<String, Set<String>>> valuesByNode = new HashMap<>();
        for (Long nodeId : nodeIds) {
            valuesByNode.put(nodeId, emptyFields(scope));
        }
        for (ClosureRow row : rows) {
            addValue(valuesByNode.get(row.nodeId()), fieldOf(row.relationId(), ids), row.value());
        }
        return toLists(valuesByNode, scope);
    }

    /**
     * @param relationId the association of a row
     * @param ids the qname ids of the chunk
     * @return the field receiving the value, the assigned specifications staging in {@link ClosureFields#SPECS_RESPECTED}
     */
    static Optional<String> fieldOf(long relationId, ClosureQNameIds ids) {
        if (relationId == ClosureQNameIds.UNKNOWN) {
            return Optional.empty();
        }
        Optional<ClosureKind> kind = ids.kindOf(relationId);
        if (kind.isPresent()) {
            return Optional.of(kind.get().fieldName());
        }
        if (relationId == ids.productListProductId()) {
            return Optional.of(ClosureFields.COLLECTIONS);
        }
        if (relationId == ids.specSourceItemId()) {
            return Optional.of(ClosureFields.SPECS_NOT_RESPECTED);
        }
        return relationId == ids.productSpecificationsId() ? Optional.of(ClosureFields.SPECS_RESPECTED) : Optional.empty();
    }

    private static void addValue(Map<String, Set<String>> fields, Optional<String> field, String value) {
        if (fields != null && field.isPresent() && fields.containsKey(field.get())) {
            fields.get(field.get()).add(value);
        }
    }

    private static Map<String, Set<String>> emptyFields(ClosureScope scope) {
        Map<String, Set<String>> fields = new LinkedHashMap<>();
        for (String field : scope.fields()) {
            fields.put(field, new LinkedHashSet<>());
        }
        return fields;
    }

    private static Map<Long, Map<String, List<String>>> toLists(Map<Long, Map<String, Set<String>>> valuesByNode,
            ClosureScope scope) {
        Map<Long, Map<String, List<String>>> result = new HashMap<>();
        for (Map.Entry<Long, Map<String, Set<String>>> entry : valuesByNode.entrySet()) {
            Map<String, Set<String>> fields = entry.getValue();
            if (scope.includesReferences()) {
                fields.get(ClosureFields.SPECS_RESPECTED).removeAll(fields.get(ClosureFields.SPECS_NOT_RESPECTED));
            }
            Map<String, List<String>> lists = new LinkedHashMap<>();
            fields.forEach((field, values) -> lists.put(field, new ArrayList<>(values)));
            result.put(entry.getKey(), lists);
        }
        return result;
    }
}
