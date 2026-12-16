/*-
 * #%L
 * beCPG Search Indexer :: Extensions
 * %%
 * Copyright (C) 2026 beCPG
 * %%
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Lesser Public License for more details.
 * 
 * You should have received a copy of the GNU General Lesser Public
 * License along with this program.  If not, see
 * <http://www.gnu.org/licenses/lgpl-3.0.html>.
 * #L%
 */
package fr.becpg.search.indexer.tenant;

import java.io.IOException;

/**
 * The search engine call of the tenant field mapping.
 */
@FunctionalInterface
public interface TenantMappingGateway {

    /**
     * Adds a {@code keyword} field to the mapping of an index.
     *
     * @param index the index
     * @param field the field name
     * @throws MappingRejectedException when the cluster refuses the mapping for good
     * @throws IOException when the cluster cannot be reached or fails transiently
     */
    void putKeywordField(String index, String field) throws IOException;

    /**
     * The cluster refused the mapping for good, for instance because the field exists with another type.
     */
    class MappingRejectedException extends IOException {

        private static final long serialVersionUID = 1L;

        /**
         * @param message what was refused
         * @param cause the cluster error
         */
        public MappingRejectedException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
