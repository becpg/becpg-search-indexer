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
package fr.becpg.search.indexer.filter;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Node types never written to the index, as prefixed QNames ({@code bcpg:productListItem}).
 * <p>
 * The indexer has no data dictionary, so it cannot expand a type into its subtypes: the subtypes come from the list generated from the content models ({@code becpg/poc/generate-excluded-types.py}). The included types are exceptions removed from the result, matched exactly like the repository's {@code beCPG.solr.enableIndexForTypes} does. Immutable, hence thread-safe.
 */
public final class ExcludedTypes {

    private final Set<String> types;

    private ExcludedTypes(Set<String> types) {
        this.types = Set.copyOf(types);
    }

    /**
     * Builds the exclusion list.
     *
     * @param excluded the configured types, taken as is
     * @param generated the types read from the generated file (roots and their subtypes)
     * @param included the types to index although excluded
     * @return the exclusion list
     */
    public static ExcludedTypes of(Collection<String> excluded, Collection<String> generated,
            Collection<String> included) {
        Set<String> types = new HashSet<>();
        addTrimmed(types, excluded);
        addTrimmed(types, generated);
        Set<String> exceptions = new HashSet<>();
        addTrimmed(exceptions, included);
        types.removeAll(exceptions);
        return new ExcludedTypes(types);
    }

    /**
     * Tells whether a type is excluded.
     *
     * @param prefixedType the prefixed QName of the type
     * @return {@code true} when nodes of that type are not indexed
     */
    public boolean contains(String prefixedType) {
        return types.contains(prefixedType);
    }

    /**
     * Returns the number of excluded types.
     *
     * @return the count
     */
    public int size() {
        return types.size();
    }

    /**
     * Tells whether nothing is excluded.
     *
     * @return {@code true} when the list is empty
     */
    public boolean isEmpty() {
        return types.isEmpty();
    }

    private static void addTrimmed(Set<String> target, Collection<String> values) {
        if (values == null) {
            return;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                target.add(value.trim());
            }
        }
    }
}
