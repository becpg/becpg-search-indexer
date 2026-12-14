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
package fr.becpg.search.indexer.acl;

import java.io.IOException;
import java.util.Optional;

import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.OpType;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch.core.GetRequest;
import org.opensearch.client.opensearch.core.GetResponse;
import org.opensearch.client.opensearch.core.IndexRequest;
import org.opensearch.client.opensearch.core.IndexResponse;
import org.opensearch.client.opensearch.indices.CreateIndexRequest;
import org.opensearch.client.opensearch.indices.ExistsRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Stores the ACL watermark as one document of the upstream state index ({@code alfresco-reindex-state}
 * by default), the same way {@code ElasticsearchWatermarkStore} stores the upstream one: optimistic
 * concurrency on {@code seq_no} / {@code primary_term}, so two trackers sharing the same state are
 * detected instead of silently overwriting each other. When no version is known (cold start, missing
 * document) the document is created with {@code op_type=create}, so a concurrent first write is
 * detected too. Keeping it in the search engine, rather than in
 * the in-memory Spring Batch repository, lets it survive pod restarts.
 */
public class OpenSearchAclWatermarkStore implements AclWatermarkStore {

    private static final Logger LOGGER = LoggerFactory.getLogger(OpenSearchAclWatermarkStore.class);
    private static final long VERSION_UNSET = -1L;
    private static final int HTTP_NOT_FOUND = 404;
    private static final int HTTP_CONFLICT = 409;

    private final OpenSearchClient client;
    private final String indexName;
    private final String documentId;
    private long lastSeqNo = VERSION_UNSET;
    private long lastPrimaryTerm = VERSION_UNSET;

    /**
     * @param client search engine client
     * @param indexName state index
     * @param documentId id of the watermark document
     */
    public OpenSearchAclWatermarkStore(OpenSearchClient client, String indexName, String documentId) {
        this.client = client;
        this.indexName = indexName;
        this.documentId = documentId;
    }

    @Override
    public synchronized Optional<AclWatermark> read() {
        try {
            GetResponse<AclWatermark> response = client.get(
                    new GetRequest.Builder().index(indexName).id(documentId).build(), AclWatermark.class);
            return remember(response);
        } catch (OpenSearchException e) {
            if (e.status() == HTTP_NOT_FOUND) {
                forgetVersion();
                return Optional.empty();
            }
            throw new AclTrackingException("Cannot read ACL watermark " + indexName + "/" + documentId, e);
        } catch (IOException e) {
            throw new AclTrackingException("Cannot read ACL watermark " + indexName + "/" + documentId, e);
        }
    }

    @Override
    public synchronized void write(AclWatermark watermark) {
        try {
            index(watermark);
        } catch (OpenSearchException e) {
            handleWriteFailure(watermark, e);
        } catch (IOException e) {
            throw new AclTrackingException("Cannot write ACL watermark " + indexName + "/" + documentId, e);
        }
    }

    private Optional<AclWatermark> remember(GetResponse<AclWatermark> response) {
        if (!response.found() || response.source() == null) {
            forgetVersion();
            return Optional.empty();
        }
        lastSeqNo = response.seqNo() == null ? VERSION_UNSET : response.seqNo();
        lastPrimaryTerm = response.primaryTerm() == null ? VERSION_UNSET : response.primaryTerm();
        return Optional.of(response.source());
    }

    private void index(AclWatermark watermark) throws IOException {
        IndexRequest.Builder<AclWatermark> builder = new IndexRequest.Builder<AclWatermark>()
                .index(indexName)
                .id(documentId)
                .document(watermark);
        if (lastSeqNo >= 0 && lastPrimaryTerm >= 0) {
            builder.ifSeqNo(lastSeqNo).ifPrimaryTerm(lastPrimaryTerm);
        } else {
            builder.opType(OpType.Create);
        }
        IndexResponse response = client.index(builder.build());
        lastSeqNo = response.seqNo();
        lastPrimaryTerm = response.primaryTerm();
    }

    private void handleWriteFailure(AclWatermark watermark, OpenSearchException e) {
        if (e.status() == HTTP_CONFLICT) {
            forgetVersion();
            throw new AclWatermarkConflictException("ACL watermark " + indexName + "/" + documentId
                    + " was updated by another process since it was read", e);
        }
        if (e.status() == HTTP_NOT_FOUND) {
            recreateIndexAndWrite(watermark);
            return;
        }
        throw new AclTrackingException("Cannot write ACL watermark " + indexName + "/" + documentId, e);
    }

    private void recreateIndexAndWrite(AclWatermark watermark) {
        LOGGER.info("State index '{}' is missing, creating it before writing the ACL watermark", indexName);
        try {
            createIndexIfMissing();
            forgetVersion();
            index(watermark);
        } catch (IOException | OpenSearchException e) {
            throw new AclTrackingException("Cannot recreate state index " + indexName, e);
        }
    }

    private void createIndexIfMissing() throws IOException {
        boolean exists = client.indices().exists(new ExistsRequest.Builder().index(indexName).build()).value();
        if (!exists) {
            client.indices().create(new CreateIndexRequest.Builder().index(indexName).settings(s -> s.hidden(true)).build());
        }
    }

    private void forgetVersion() {
        lastSeqNo = VERSION_UNSET;
        lastPrimaryTerm = VERSION_UNSET;
    }
}
