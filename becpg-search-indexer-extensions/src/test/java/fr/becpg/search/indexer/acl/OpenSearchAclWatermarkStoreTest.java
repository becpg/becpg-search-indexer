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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.OpType;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch.core.GetRequest;
import org.opensearch.client.opensearch.core.GetResponse;
import org.opensearch.client.opensearch.core.IndexRequest;
import org.opensearch.client.opensearch.core.IndexResponse;

class OpenSearchAclWatermarkStoreTest {

    private static final String INDEX = "alfresco-reindex-state";
    private static final String DOCUMENT_ID = "becpg-acl-watermark";

    private OpenSearchClient client;
    private OpenSearchAclWatermarkStore store;

    @BeforeEach
    void setUp() {
        client = mock(OpenSearchClient.class);
        store = new OpenSearchAclWatermarkStore(client, INDEX, DOCUMENT_ID);
    }

    @Test
    void missingDocumentReadsAsEmpty() throws IOException {
        GetResponse<AclWatermark> response = getResponse(false, null);
        when(client.get(any(GetRequest.class), eq(AclWatermark.class))).thenReturn(response);

        assertTrue(store.read().isEmpty());
    }

    @Test
    void missingIndexReadsAsEmpty() throws IOException {
        OpenSearchException notFound = openSearchException(404);
        when(client.get(any(GetRequest.class), eq(AclWatermark.class))).thenThrow(notFound);

        assertTrue(store.read().isEmpty());
    }

    @Test
    void writeAfterReadIsGuardedByTheReadVersion() throws IOException {
        AclWatermark stored = new AclWatermark();
        GetResponse<AclWatermark> response = getResponse(true, stored);
        when(response.seqNo()).thenReturn(7L);
        when(response.primaryTerm()).thenReturn(2L);
        when(client.get(any(GetRequest.class), eq(AclWatermark.class))).thenReturn(response);
        givenIndexResponse();

        assertSame(stored, store.read().orElseThrow());
        store.write(new AclWatermark());

        IndexRequest<AclWatermark> request = capturedIndexRequest();
        assertEquals(7L, request.ifSeqNo());
        assertEquals(2L, request.ifPrimaryTerm());
        assertEquals(DOCUMENT_ID, request.id());
    }

    @Test
    void firstWriteOnlyCreatesTheDocument() throws IOException {
        givenIndexResponse();

        store.write(new AclWatermark());

        IndexRequest<AclWatermark> request = capturedIndexRequest();
        assertNull(request.ifSeqNo());
        assertEquals(OpType.Create, request.opType());
    }

    @Test
    void writeAfterReadDoesNotForceCreation() throws IOException {
        GetResponse<AclWatermark> response = getResponse(true, new AclWatermark());
        when(response.seqNo()).thenReturn(7L);
        when(response.primaryTerm()).thenReturn(2L);
        when(client.get(any(GetRequest.class), eq(AclWatermark.class))).thenReturn(response);
        givenIndexResponse();

        store.read();
        store.write(new AclWatermark());

        assertNull(capturedIndexRequest().opType());
    }

    @Test
    void versionConflictIsReported() throws IOException {
        OpenSearchException conflict = openSearchException(409);
        when(client.index(any(IndexRequest.class))).thenThrow(conflict);

        assertThrows(AclWatermarkConflictException.class, () -> store.write(new AclWatermark()));
    }

    @Test
    void unreachableEngineIsATrackingFailure() throws IOException {
        when(client.get(any(GetRequest.class), eq(AclWatermark.class))).thenThrow(new IOException("connection refused"));

        assertThrows(AclTrackingException.class, store::read);
    }

    @SuppressWarnings("unchecked")
    private static GetResponse<AclWatermark> getResponse(boolean found, AclWatermark source) {
        GetResponse<AclWatermark> response = mock(GetResponse.class);
        when(response.found()).thenReturn(found);
        when(response.source()).thenReturn(source);
        return response;
    }

    private void givenIndexResponse() throws IOException {
        IndexResponse indexResponse = mock(IndexResponse.class);
        when(indexResponse.seqNo()).thenReturn(8L);
        when(indexResponse.primaryTerm()).thenReturn(2L);
        when(client.index(any(IndexRequest.class))).thenReturn(indexResponse);
    }

    @SuppressWarnings("unchecked")
    private IndexRequest<AclWatermark> capturedIndexRequest() throws IOException {
        ArgumentCaptor<IndexRequest<AclWatermark>> captor = ArgumentCaptor.forClass(IndexRequest.class);
        verify(client).index(captor.capture());
        return captor.getValue();
    }

    private static OpenSearchException openSearchException(int status) {
        OpenSearchException exception = mock(OpenSearchException.class);
        when(exception.status()).thenReturn(status);
        return exception;
    }
}
