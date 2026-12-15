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
package fr.becpg.search.indexer.startup;

import java.io.IOException;

import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch._types.mapping.DynamicMapping;
import org.opensearch.client.opensearch._types.mapping.TypeMapping;
import org.opensearch.client.opensearch.indices.GetMappingRequest;
import org.opensearch.client.opensearch.indices.get_mapping.IndexMappingRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the content index mapping from OpenSearch. The Alfresco repository creates the index with {@code dynamic: false};
 * an index created by a write, or still without mapping, is dynamic, so the flag tells the two apart.
 */
public class OpenSearchContentIndexMappingProbe implements ContentIndexMappingProbe {

    private static final Logger LOGGER = LoggerFactory.getLogger(OpenSearchContentIndexMappingProbe.class);
    private static final int NOT_FOUND = 404;

    private final OpenSearchClient client;

    /**
     * @param client the client configured by the upstream indexer
     */
    public OpenSearchContentIndexMappingProbe(OpenSearchClient client) {
        this.client = client;
    }

    @Override
    public boolean isRepositoryMappingInstalled(String index) {
        try {
            for (IndexMappingRecord mappingRecord : client.indices().getMapping(GetMappingRequest.of(b -> b.index(index))).result().values()) {
                if (!isStatic(mappingRecord.mappings())) {
                    return false;
                }
            }
            return true;
        } catch (OpenSearchException e) {
            if (e.status() != NOT_FOUND) {
                LOGGER.warn("Cannot read the mapping of index {}: {}", index, e.getMessage());
            }
            return false;
        } catch (IOException e) {
            LOGGER.warn("Cannot reach the search engine to read the mapping of index {}: {}", index, e.getMessage());
            return false;
        }
    }

    static boolean isStatic(TypeMapping mapping) {
        return mapping != null && mapping.dynamic() == DynamicMapping.False;
    }
}
