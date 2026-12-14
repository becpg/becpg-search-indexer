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

import java.io.IOException;
import java.util.List;
import java.util.OptionalLong;

import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.Bytes;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch.cat.indices.IndicesRecord;

/**
 * Reads index and cluster figures from OpenSearch for the status and refreshes the node index for the await endpoint.
 */
public class SearchEngineProbe {

    private static final int NOT_FOUND = 404;

    private final OpenSearchClient client;

    /**
     * Creates the probe.
     *
     * @param client the OpenSearch client
     */
    public SearchEngineProbe(OpenSearchClient client) {
        this.client = client;
    }

    /**
     * Counts the top-level documents of an index.
     *
     * @param index the index or alias name
     * @return the document count, 0 when the index does not exist
     * @throws IOException when OpenSearch cannot be reached
     */
    public long countDocuments(String index) throws IOException {
        try {
            return client.count(c -> c.index(index)).count();
        } catch (OpenSearchException e) {
            if (e.status() == NOT_FOUND) {
                return 0L;
            }
            throw e;
        }
    }

    /**
     * Returns the total store size (primaries and replicas) of an index, summed over the indices behind an alias.
     *
     * @param index the index or alias name
     * @return the size in bytes, or empty when OpenSearch reports none
     * @throws IOException when OpenSearch cannot be reached
     */
    public OptionalLong storeSizeBytes(String index) throws IOException {
        List<IndicesRecord> records = client.cat().indices(i -> i.index(index).bytes(Bytes.Bytes)).valueBody();
        return StoreSizeParser.sum(records.stream().map(IndicesRecord::storeSize).toList());
    }

    /**
     * Returns the cluster health colour.
     *
     * @return {@code green}, {@code yellow} or {@code red}
     * @throws IOException when OpenSearch cannot be reached
     */
    public String clusterHealth() throws IOException {
        return client.cluster().health().status().jsonValue();
    }

    /**
     * Refreshes an index so that the documents indexed so far become searchable.
     *
     * @param index the index or alias name
     * @throws IOException when OpenSearch cannot be reached
     */
    public void refresh(String index) throws IOException {
        client.indices().refresh(r -> r.index(index));
    }
}
