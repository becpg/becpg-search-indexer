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
import java.util.Optional;

import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch.core.GetResponse;

/**
 * Reads the upstream watermark document straight from the state index.
 * <p>
 * The upstream {@code ElasticsearchWatermarkStore.read()} is deliberately not used: it records the document's sequence number for its optimistic concurrency guard, and a read from another thread would make the scheduler's next write look like a conflict, which terminates the JVM.
 */
public class WatermarkReader {

    /** Id of the watermark document, mirrored from {@code ElasticsearchWatermarkStore.WATERMARK_DOC_ID}. */
    public static final String WATERMARK_DOC_ID = "reindexByDate-watermark";

    private static final int NOT_FOUND = 404;

    private final OpenSearchClient client;
    private final String stateIndex;

    /**
     * Creates the reader.
     *
     * @param client the OpenSearch client
     * @param stateIndex the state index name
     */
    public WatermarkReader(OpenSearchClient client, String stateIndex) {
        this.client = client;
        this.stateIndex = stateIndex;
    }

    /**
     * Reads the current watermark (GET is real time in OpenSearch, no refresh needed).
     *
     * @return the watermark, or empty when none has been written yet
     * @throws IOException when OpenSearch cannot be reached
     */
    public Optional<IndexerWatermark> read() throws IOException {
        try {
            GetResponse<IndexerWatermark> response = client.get(g -> g.index(stateIndex).id(WATERMARK_DOC_ID),
                    IndexerWatermark.class);
            if (!response.found() || response.source() == null) {
                return Optional.empty();
            }
            return Optional.of(response.source());
        } catch (OpenSearchException e) {
            if (e.status() == NOT_FOUND) {
                return Optional.empty();
            }
            throw e;
        }
    }
}
