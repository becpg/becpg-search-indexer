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

import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch._types.mapping.Property;
import org.opensearch.client.opensearch.indices.PutMappingRequest;

/**
 * Puts the tenant field mapping with the upstream OpenSearch client.
 */
public class OpenSearchTenantMappingGateway implements TenantMappingGateway {

    private static final int STATUS_BAD_REQUEST = 400;

    private final OpenSearchClient client;

    /**
     * @param client the upstream OpenSearch client
     */
    public OpenSearchTenantMappingGateway(OpenSearchClient client) {
        this.client = client;
    }

    @Override
    public void putKeywordField(String index, String field) throws IOException {
        Property keyword = Property.of(property -> property.keyword(builder -> builder));
        PutMappingRequest request = PutMappingRequest.of(builder -> builder.index(index).properties(field, keyword));
        try {
            client.indices().putMapping(request);
        } catch (OpenSearchException e) {
            if (e.status() == STATUS_BAD_REQUEST) {
                throw new MappingRejectedException("mapping of " + field + " refused: " + e.getMessage(), e);
            }
            throw new IOException("mapping of " + field + " failed with status " + e.status(), e);
        }
    }
}
