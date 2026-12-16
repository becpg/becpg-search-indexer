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
package fr.becpg.search.indexer.closure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import jakarta.json.Json;
import jakarta.json.JsonObject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.ErrorCause;
import org.opensearch.client.opensearch._types.ErrorResponse;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch._types.mapping.DynamicMapping;
import org.opensearch.client.opensearch.core.BulkRequest;
import org.opensearch.client.opensearch.core.BulkResponse;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.opensearch.core.bulk.BulkOperation;
import org.opensearch.client.opensearch.core.bulk.BulkResponseItem;
import org.opensearch.client.opensearch.core.bulk.OperationType;
import org.opensearch.client.opensearch.indices.CreateIndexRequest;
import org.opensearch.client.opensearch.indices.ExistsRequest;
import org.opensearch.client.opensearch.indices.OpenSearchIndicesClient;
import org.opensearch.client.transport.endpoints.BooleanResponse;

class OpenSearchClosureBacklogTest {

    private static final String BACKLOG_INDEX = "becpg-closure-backlog";
    private static final String INDEX = "alfresco";
    private static final EntityNode NODE = new EntityNode(7L, "u7");
    private static final long NOW = 1_000L;

    private final OpenSearchClient client = mock(OpenSearchClient.class);
    private final OpenSearchIndicesClient indices = mock(OpenSearchIndicesClient.class);
    private final OpenSearchClosureBacklog backlog = new OpenSearchClosureBacklog(client, BACKLOG_INDEX,
            new OpenSearchClosureBacklog.BacklogSettings(2, () -> NOW));

    @BeforeEach
    void backlogIndexExists() throws IOException {
        when(client.indices()).thenReturn(indices);
        when(indices.exists(any(ExistsRequest.class))).thenReturn(new BooleanResponse(true));
        when(client.bulk(any(BulkRequest.class))).thenReturn(BulkResponse.of(response -> response.errors(false)
                .items(List.of()).took(1L)));
    }

    @Test
    void documentIdIsDeterministicPerIndexScopeAndEntity() {
        String id = OpenSearchClosureBacklog.documentIdOf(INDEX, ClosureScope.WHERE_USED, 7L);

        assertThat(id).isEqualTo(OpenSearchClosureBacklog.documentIdOf(INDEX, ClosureScope.WHERE_USED, 7L))
                .isNotEqualTo(OpenSearchClosureBacklog.documentIdOf(INDEX, ClosureScope.ALL, 7L))
                .isNotEqualTo(OpenSearchClosureBacklog.documentIdOf("other", ClosureScope.WHERE_USED, 7L));
    }

    @Test
    void entityQueuedTwiceOverwritesOneDocument() throws IOException {
        backlog.add(INDEX, ClosureScope.WHERE_USED, List.of(NODE));
        backlog.add(INDEX, ClosureScope.WHERE_USED, List.of(NODE));

        List<String> ids = new ArrayList<>();
        for (BulkRequest request : bulkRequests(2)) {
            for (BulkOperation operation : request.operations()) {
                assertThat(operation.isIndex()).isTrue();
                ids.add(operation.index().id());
            }
        }
        assertThat(ids).containsExactly("alfresco|WHERE_USED|7", "alfresco|WHERE_USED|7");
    }

    @Test
    void addWritesByBulksOfTheConfiguredSize() throws IOException {
        backlog.add(INDEX, ClosureScope.ALL, List.of(NODE, new EntityNode(8L, "u8"), new EntityNode(9L, "u9")));

        assertThat(bulkRequests(2)).extracting(request -> request.operations().size()).containsExactly(2, 1);
    }

    @Test
    void missingBacklogIndexIsCreatedOnceWithAStrictMapping() throws IOException {
        when(indices.exists(any(ExistsRequest.class))).thenReturn(new BooleanResponse(false));

        backlog.add(INDEX, ClosureScope.ALL, List.of(NODE));
        backlog.add(INDEX, ClosureScope.ALL, List.of(NODE));

        ArgumentCaptor<CreateIndexRequest> request = ArgumentCaptor.forClass(CreateIndexRequest.class);
        verify(indices).create(request.capture());
        assertThat(request.getValue().index()).isEqualTo(BACKLOG_INDEX);
        assertThat(request.getValue().mappings().dynamic()).isEqualTo(DynamicMapping.Strict);
        assertThat(request.getValue().mappings().properties()).containsOnlyKeys("index", "scope", "entityId", "uuid",
                "queuedAt");
    }

    @Test
    void emptyAddWritesNothing() throws IOException {
        backlog.add(INDEX, ClosureScope.ALL, List.of());

        verify(client, never()).bulk(any(BulkRequest.class));
    }

    @Test
    void nextReadsTheOldestEntriesOfOneIndexWithinTheResultWindow() throws IOException {
        when(client.search(any(SearchRequest.class), eq(JsonData.class))).thenThrow(new IOException("stop"));

        assertThrows(IOException.class, () -> backlog.next(INDEX, 50_000));

        ArgumentCaptor<SearchRequest> request = ArgumentCaptor.forClass(SearchRequest.class);
        verify(client).search(request.capture(), eq(JsonData.class));
        assertThat(request.getValue().size()).isEqualTo(OpenSearchClosureBacklog.MAX_RESULT_WINDOW);
        assertThat(request.getValue().seqNoPrimaryTerm()).isTrue();
        assertThat(request.getValue().sort().get(0).field().field()).isEqualTo("queuedAt");
        assertThat(request.getValue().query().term().value().stringValue()).isEqualTo(INDEX);
    }

    @Test
    void missingBacklogIndexHoldsNothing() throws IOException {
        when(client.search(any(SearchRequest.class), eq(JsonData.class))).thenThrow(error(404, "index_not_found_exception"));

        assertThat(backlog.next(INDEX, 10)).isEmpty();
    }

    @Test
    void entryIsReadBackFromItsSource() {
        JsonObject source = Json.createObjectBuilder().add("index", INDEX).add("scope", "REFERENCES").add("entityId", 7L)
                .add("uuid", "u7").add("queuedAt", NOW).build();
        ClosureBacklog.Version version = new ClosureBacklog.Version(3L, 1L);

        assertThat(OpenSearchClosureBacklog.entryOf(source, version))
                .isEqualTo(new ClosureBacklog.Entry(INDEX, ClosureScope.REFERENCES, NODE, NOW, version));
    }

    @Test
    void removalIsConditionalOnTheVersionRead() throws IOException {
        backlog.remove(List.of(new ClosureBacklog.Entry(INDEX, ClosureScope.ALL, NODE, NOW, new ClosureBacklog.Version(3L, 1L)),
                new ClosureBacklog.Entry(INDEX, ClosureScope.WHERE_USED, NODE, NOW, ClosureBacklog.Version.NONE)));

        List<BulkOperation> operations = bulkRequests(1).get(0).operations();
        assertThat(operations.get(0).delete().id()).isEqualTo("alfresco|ALL|7");
        assertThat(operations.get(0).delete().ifSeqNo()).isEqualTo(3L);
        assertThat(operations.get(0).delete().ifPrimaryTerm()).isEqualTo(1L);
        assertThat(operations.get(1).delete().ifSeqNo()).isNull();
    }

    @Test
    void entryQueuedAgainOrAlreadyGoneIsNotARemovalError() {
        BulkResponse response = bulkResponse(item("a", 409, "version_conflict_engine_exception"),
                item("b", 404, "not_found"));

        assertDoesNotThrow(() -> OpenSearchClosureBacklog.failOnErrors(response, true));
        assertThrows(IOException.class, () -> OpenSearchClosureBacklog.failOnErrors(response, false));
    }

    @Test
    void rejectedWriteFails() {
        BulkResponse response = bulkResponse(item("a", 429, "es_rejected_execution_exception"));

        assertThrows(IOException.class, () -> OpenSearchClosureBacklog.failOnErrors(response, true));
    }

    private List<BulkRequest> bulkRequests(int count) throws IOException {
        ArgumentCaptor<BulkRequest> request = ArgumentCaptor.forClass(BulkRequest.class);
        verify(client, times(count)).bulk(request.capture());
        return request.getAllValues();
    }

    private static BulkResponse bulkResponse(BulkResponseItem... items) {
        return BulkResponse.of(response -> response.errors(true).items(List.of(items)).took(1L));
    }

    private static BulkResponseItem item(String id, int status, String errorType) {
        return BulkResponseItem.of(item -> item.operationType(OperationType.Delete).id(id).index(BACKLOG_INDEX).status(status)
                .error(cause(errorType)));
    }

    private static OpenSearchException error(int status, String type) {
        return new OpenSearchException(ErrorResponse.of(response -> response.status(status).error(cause(type))));
    }

    private static ErrorCause cause(String type) {
        return ErrorCause.of(cause -> cause.type(type).reason(type));
    }
}
