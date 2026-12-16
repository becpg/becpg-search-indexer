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
