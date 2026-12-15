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
