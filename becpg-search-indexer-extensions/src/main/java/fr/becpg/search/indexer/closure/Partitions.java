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
import java.util.List;

/**
 * Splits the values bound in a SQL {@code IN} list so no list exceeds a given size.
 */
public final class Partitions {

    private Partitions() {
    }

    /**
     * @param values the values of a whole chunk
     * @param size the maximum number of values of a partition
     * @param <T> the value type
     * @return the partitions in order, empty when there is no value
     * @throws IllegalArgumentException if the size is not positive
     */
    public static <T> List<List<T>> of(Collection<T> values, int size) {
        if (size <= 0) {
            throw new IllegalArgumentException("The partition size must be positive: " + size);
        }
        List<T> all = new ArrayList<>(values);
        List<List<T>> partitions = new ArrayList<>();
        for (int start = 0; start < all.size(); start += size) {
            partitions.add(all.subList(start, Math.min(start + size, all.size())));
        }
        return partitions;
    }
}
