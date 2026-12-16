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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import jakarta.json.Json;
import jakarta.json.JsonValue;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch.core.ClearScrollRequest;
import org.opensearch.client.opensearch.core.ScrollRequest;
import org.opensearch.client.opensearch.core.ScrollResponse;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.opensearch.core.SearchResponse;
import org.opensearch.client.opensearch.core.search.Hit;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch._types.ErrorCause;
import org.opensearch.client.opensearch._types.ErrorResponse;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch.core.bulk.BulkResponseItem;
import org.opensearch.client.opensearch.core.bulk.OperationType;
import org.opensearch.client.opensearch.core.mget.MultiGetResponseItem;

class OpenSearchEntityDocumentGatewayTest {

    @Test
    void referencingLookupStaysWithinTheResultWindow() throws IOException {
        OpenSearchClient client = mock(OpenSearchClient.class);
        when(client.search(any(SearchRequest.class), eq(JsonData.class))).thenThrow(new IOException("stop"));
        OpenSearchEntityDocumentGateway gateway = new OpenSearchEntityDocumentGateway(client);

        assertThrows(IOException.class, () -> gateway.findReferencing("becpg", List.of("becpg_collections"),
                List.of("workspace://SpacesStore/a"), 10_201));

        ArgumentCaptor<SearchRequest> request = ArgumentCaptor.forClass(SearchRequest.class);
        verify(client).search(request.capture(), eq(JsonData.class));
        assertThat(request.getValue().size()).isEqualTo(OpenSearchEntityDocumentGateway.MAX_RESULT_WINDOW);
    }

    @Test
    void referencingLookupBeyondTheResultWindowScrollsUntilAPageIsNotFull() throws IOException {
        OpenSearchClient client = mock(OpenSearchClient.class);
        when(client.search(any(SearchRequest.class), eq(JsonData.class))).thenReturn(searchPage("s1",
                OpenSearchEntityDocumentGateway.MAX_RESULT_WINDOW));
        when(client.scroll(any(ScrollRequest.class), eq(JsonData.class))).thenReturn(scrollPage("s2", 3));
        OpenSearchEntityDocumentGateway gateway = new OpenSearchEntityDocumentGateway(client);

        List<String> ids = gateway.findReferencing("becpg", List.of("becpg_collections"), List.of("workspace://SpacesStore/a"),
                200_000);

        assertThat(ids).hasSize(OpenSearchEntityDocumentGateway.MAX_RESULT_WINDOW + 3);
        ArgumentCaptor<SearchRequest> request = ArgumentCaptor.forClass(SearchRequest.class);
        verify(client).search(request.capture(), eq(JsonData.class));
        assertThat(request.getValue().scroll()).isNotNull();
        verify(client).scroll(any(ScrollRequest.class), eq(JsonData.class));
        verify(client).clearScroll(any(ClearScrollRequest.class));
    }

    @Test
    void nestedLookupSearchesTheLineReferenceOfEveryListInOneQuery() {
        String json = OpenSearchEntityDocumentGateway.nestedValuesQuery(List.of("dl_ingList.LINE_ID", "dl_nutList.LINE_ID"),
                List.of("workspace://SpacesStore/a", "workspace://SpacesStore/b")).toJsonString();

        assertThat(json).isEqualTo("{\"bool\":{\"minimum_should_match\":\"1\",\"should\":["
                + "{\"nested\":{\"path\":\"dl_ingList\",\"query\":{\"terms\":{\"dl_ingList.LINE_ID\":"
                + "[\"workspace://SpacesStore/a\",\"workspace://SpacesStore/b\"]}}}},"
                + "{\"nested\":{\"path\":\"dl_nutList\",\"query\":{\"terms\":{\"dl_nutList.LINE_ID\":"
                + "[\"workspace://SpacesStore/a\",\"workspace://SpacesStore/b\"]}}}}]}}");
    }

    @Test
    void nestedLookupIsOneSearchWithoutSourceWithinTheResultWindow() throws IOException {
        OpenSearchClient client = mock(OpenSearchClient.class);
        when(client.search(any(SearchRequest.class), eq(JsonData.class))).thenThrow(new IOException("stop"));
        OpenSearchEntityDocumentGateway gateway = new OpenSearchEntityDocumentGateway(client);

        assertThrows(IOException.class, () -> gateway.findByNestedValues("becpg", List.of("dl_ingList.LINE_ID"),
                List.of("workspace://SpacesStore/a"), 20_000));

        ArgumentCaptor<SearchRequest> request = ArgumentCaptor.forClass(SearchRequest.class);
        verify(client).search(request.capture(), eq(JsonData.class));
        assertThat(request.getValue().size()).isEqualTo(OpenSearchEntityDocumentGateway.MAX_RESULT_WINDOW);
        assertThat(request.getValue().source().fetch()).isFalse();
    }

    @Test
    void nestedLookupWithoutPathOrValueSearchesNothing() throws IOException {
        OpenSearchClient client = mock(OpenSearchClient.class);
        OpenSearchEntityDocumentGateway gateway = new OpenSearchEntityDocumentGateway(client);

        assertThat(gateway.findByNestedValues("becpg", List.of(), List.of("a"), 10)).isEmpty();
        assertThat(gateway.findByNestedValues("becpg", List.of("dl_ingList.LINE_ID"), List.of(), 10)).isEmpty();
        verifyNoInteractions(client);
    }

    @Test
    void missingDocumentIsNotAnError() {
        assertDoesNotThrow(() -> OpenSearchEntityDocumentGateway.failOnUpdateErrors(
                List.of(updateItem("a", 404, "document_missing_exception"), updateItem("b", 200, null))));
    }

    @Test
    void otherUpdateErrorFailsTheWrite() {
        assertThrows(IOException.class, () -> OpenSearchEntityDocumentGateway.failOnUpdateErrors(
                List.of(updateItem("a", 429, "es_rejected_execution_exception"))));
    }

    @Test
    void conflictingMappingIsAPermanentRejection() {
        assertThat(OpenSearchEntityDocumentGateway.isPermanentRejection(error(400, "illegal_argument_exception"))).isTrue();
        assertThat(OpenSearchEntityDocumentGateway.isPermanentRejection(error(503, "timeout_exception"))).isFalse();
    }

    @Test
    void readsArraysAndSingleValuesOfThePresentFields() {
        JsonValue source = Json.createObjectBuilder()
                .add("becpg_wused_compo", Json.createArrayBuilder().add("a").add("b"))
                .add("becpg_wused_packaging", "c")
                .build();

        Map<String, List<String>> values = OpenSearchEntityDocumentGateway.keywordFieldsOf(source,
                List.of("becpg_wused_compo", "becpg_wused_packaging", "becpg_wused_resource"));

        assertThat(values).containsEntry("becpg_wused_compo", List.of("a", "b")).containsEntry("becpg_wused_packaging",
                List.of("c")).doesNotContainKey("becpg_wused_resource");
    }

    @Test
    void failedMultiGetItemFailsTheRead() {
        MultiGetResponseItem<JsonData> failure = MultiGetResponseItem.of(item -> item.failure(error -> error.id("a")
                .index("alfresco").error(cause("no_shard_available_action_exception"))));

        assertThrows(IOException.class, () -> OpenSearchEntityDocumentGateway.keywordFieldsByDocument(List.of(failure),
                List.of("becpg_wused_compo")));
    }

    @Test
    void documentNotFoundHasNoPreviousValue() throws IOException {
        MultiGetResponseItem<JsonData> missing = MultiGetResponseItem.of(item -> item.result(result -> result.id("a")
                .index("alfresco").found(false)));

        assertThat(OpenSearchEntityDocumentGateway.keywordFieldsByDocument(List.of(missing), List.of("becpg_wused_compo")))
                .isEmpty();
    }

    private static OpenSearchException error(int status, String type) {
        return new OpenSearchException(ErrorResponse.of(response -> response.status(status).error(cause(type))));
    }

    private static ErrorCause cause(String type) {
        return ErrorCause.of(cause -> cause.type(type).reason(type));
    }

    private static BulkResponseItem updateItem(String id, int status, String errorType) {
        return BulkResponseItem.of(item -> {
            item.operationType(OperationType.Update).id(id).index("alfresco").status(status);
            if (errorType != null) {
                item.error(cause(errorType));
            }
            return item;
        });
    }

    private static SearchResponse<JsonData> searchPage(String scrollId, int size) {
        return SearchResponse.searchResponseOf(response -> response.took(1L).timedOut(false).scrollId(scrollId)
                .shards(shards -> shards.total(1).successful(1).failed(0)).hits(hits -> hits.hits(hits(size))));
    }

    private static ScrollResponse<JsonData> scrollPage(String scrollId, int size) {
        return ScrollResponse.of(response -> response.took(1L).timedOut(false).scrollId(scrollId)
                .shards(shards -> shards.total(1).successful(1).failed(0)).hits(hits -> hits.hits(hits(size))));
    }

    private static List<Hit<JsonData>> hits(int size) {
        List<Hit<JsonData>> hits = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            String id = "d" + i;
            hits.add(Hit.of(hit -> hit.id(id).index("becpg")));
        }
        return hits;
    }
}
