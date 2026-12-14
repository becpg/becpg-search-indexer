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
package fr.becpg.search.indexer.admin;

import java.util.List;
import java.util.OptionalLong;

/**
 * Sums the {@code store.size} column of {@code _cat/indices} requested with {@code bytes=b}.
 */
public final class StoreSizeParser {

    private StoreSizeParser() {
    }

    /**
     * Sums the sizes, ignoring blank or non numeric values (closed or red indices report none).
     *
     * @param sizes the raw column values
     * @return the total in bytes, or empty when no value could be read
     */
    public static OptionalLong sum(List<String> sizes) {
        long total = 0L;
        boolean found = false;
        for (String size : sizes) {
            OptionalLong parsed = parse(size);
            if (parsed.isPresent()) {
                total += parsed.getAsLong();
                found = true;
            }
        }
        return found ? OptionalLong.of(total) : OptionalLong.empty();
    }

    private static OptionalLong parse(String size) {
        if (size == null || size.isBlank()) {
            return OptionalLong.empty();
        }
        try {
            return OptionalLong.of(Long.parseLong(size.trim()));
        } catch (NumberFormatException e) {
            return OptionalLong.empty();
        }
    }
}
