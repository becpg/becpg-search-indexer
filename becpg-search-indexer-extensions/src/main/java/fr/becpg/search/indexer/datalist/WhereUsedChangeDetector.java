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

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import fr.becpg.search.indexer.closure.ClosureFields;
import fr.becpg.search.indexer.closure.EntityNode;

/**
 * Tells which written entities got a different where-used closure, so only their ancestors are recomputed.
 * <p>
 * A document that never received a where-used field (first indexing, rebuilt index) does not count as changed: its ancestors are written by their own indexing, and a full reindex does not cascade over the whole graph.
 */
public final class WhereUsedChangeDetector {

    private WhereUsedChangeDetector() {
    }

    /**
     * @param entities the entities written
     * @param fields the fields about to be written, by entity id
     * @param previous the where-used fields already in the index, by document id, for the documents found
     * @return the database ids of the entities whose where-used closure changed
     */
    public static Set<Long> changedEntities(Collection<EntityNode> entities, Map<Long, Map<String, Object>> fields,
            Map<String, Map<String, List<String>>> previous) {
        Set<Long> changed = new HashSet<>();
        for (EntityNode entity : entities) {
            Map<String, List<String>> indexed = previous.get(entity.uuid());
            Map<String, Object> written = fields.get(entity.id());
            if (indexed != null && written != null && differs(indexed, written)) {
                changed.add(entity.id());
            }
        }
        return changed;
    }

    private static boolean differs(Map<String, List<String>> indexed, Map<String, Object> written) {
        for (String field : ClosureFields.whereUsedFields()) {
            if (indexed.containsKey(field) && !new HashSet<>(indexed.get(field)).equals(asSet(written.get(field)))) {
                return true;
            }
        }
        return false;
    }

    private static Set<Object> asSet(Object values) {
        return values instanceof Collection<?> collection ? new HashSet<>(collection) : Set.of();
    }
}
