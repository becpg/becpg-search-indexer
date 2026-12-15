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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import fr.becpg.search.indexer.closure.ClosureQNameIds;

/**
 * The {@code alf_qname} ids of the model names a chunk binds, both ways.
 * <p>
 * A name the repository never used has no id: it is bound as {@link ClosureQNameIds#UNKNOWN}, which matches no row.
 */
public final class QNameIds {

    private final Map<String, Long> idsByName;
    private final Map<Long, String> namesById = new HashMap<>();

    /**
     * @param idsByName the ids found, by {@code prefix:localName}
     */
    public QNameIds(Map<String, Long> idsByName) {
        this.idsByName = Map.copyOf(idsByName);
        idsByName.forEach((name, id) -> namesById.put(id, name));
    }

    /**
     * @param name a {@code prefix:localName}
     * @return its id, or {@link ClosureQNameIds#UNKNOWN}
     */
    public long id(String name) {
        return idsByName.getOrDefault(name, ClosureQNameIds.UNKNOWN);
    }

    /**
     * @param names some {@code prefix:localName}
     * @return the ids of the names found, or a single {@link ClosureQNameIds#UNKNOWN} so an {@code IN} list is never empty
     */
    public List<Long> ids(Collection<String> names) {
        List<Long> ids = new ArrayList<>();
        for (String name : names) {
            Long id = idsByName.get(name);
            if (id != null) {
                ids.add(id);
            }
        }
        return ids.isEmpty() ? List.of(ClosureQNameIds.UNKNOWN) : ids;
    }

    /**
     * @param id an id read back from a row
     * @return its {@code prefix:localName}, when it is one of the resolved names
     */
    public Optional<String> name(long id) {
        return Optional.ofNullable(namesById.get(id));
    }

    /**
     * @return the ids of the closure queries
     */
    public ClosureQNameIds closureIds() {
        return ClosureQNameIds.of(idsByName);
    }
}
