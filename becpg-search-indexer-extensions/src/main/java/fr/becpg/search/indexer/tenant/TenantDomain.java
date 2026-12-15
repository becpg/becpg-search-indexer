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

/**
 * The Alfresco tenant of a node, derived from the identifier of its store.
 * <p>
 * Alfresco multi-tenancy ({@code MultiTServiceImpl}) prefixes the store identifier of a tenant with {@code @<tenant>@}: the nodes of tenant {@code acme} live in {@code workspace://@acme@SpacesStore} and {@code archive://@acme@SpacesStore}, in the same database as the default domain. The default domain, which every beCPG instance uses today, is written as {@value #DEFAULT}, the value the Solr indexes of Alfresco give to their {@code TENANT} field: an explicit term is easier to filter on than an empty string, which a {@code term} query and a missing field would confuse.
 */
public final class TenantDomain {

    /** Name of the indexed field. */
    public static final String FIELD = "TENANT";

    /** Value of {@value #FIELD} for the default domain. */
    public static final String DEFAULT = "_DEFAULT_";

    private static final char SEPARATOR = '@';

    private TenantDomain() {
    }

    /**
     * @param storeIdentifier the {@code alf_store.identifier} of a node ({@code SpacesStore}, {@code @acme@SpacesStore})
     * @return the tenant domain, or {@value #DEFAULT} for the default domain
     */
    public static String ofStoreIdentifier(String storeIdentifier) {
        if (storeIdentifier == null || storeIdentifier.isEmpty() || storeIdentifier.charAt(0) != SEPARATOR) {
            return DEFAULT;
        }
        int end = storeIdentifier.indexOf(SEPARATOR, 1);
        if (end <= 1) {
            return DEFAULT;
        }
        return storeIdentifier.substring(1, end);
    }
}
