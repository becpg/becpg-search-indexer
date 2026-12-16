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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;

import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.ErrorCause;
import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch._types.Time;
import org.opensearch.client.opensearch._types.mapping.Property;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch.core.BulkRequest;
import org.opensearch.client.opensearch.core.BulkResponse;
import org.opensearch.client.opensearch.core.ClearScrollRequest;
import org.opensearch.client.opensearch.core.MgetRequest;
import org.opensearch.client.opensearch.core.MgetResponse;
import org.opensearch.client.opensearch.core.ScrollRequest;
import org.opensearch.client.opensearch.core.ScrollResponse;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.opensearch.core.SearchResponse;
import org.opensearch.client.opensearch.core.bulk.BulkOperation;
import org.opensearch.client.opensearch.core.bulk.BulkResponseItem;
import org.opensearch.client.opensearch.core.bulk.UpdateOperation;
import org.opensearch.client.opensearch.core.mget.MultiGetResponseItem;
import org.opensearch.client.opensearch.core.search.Hit;
import org.opensearch.client.opensearch.indices.GetIndicesSettingsRequest;
import org.opensearch.client.opensearch.indices.IndexSettings;
import org.opensearch.client.opensearch.indices.IndexState;
import org.opensearch.client.opensearch.indices.PutMappingRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link EntityDocumentGateway} on the {@link OpenSearchClient} the upstream indexer configures.
 * <p>
 * The writes are {@code doc} partial updates: OpenSearch merges the fields into the stored source, the client never reads nor sends the rest of the document, and no script is compiled (the update script cache is already filled by the upstream writers).
 */
public class OpenSearchEntityDocumentGateway implements EntityDocumentGateway {

    private static final Logger LOGGER = LoggerFactory.getLogger(OpenSearchEntityDocumentGateway.class);

    private static final int RETRY_ON_CONFLICT = 3;
    private static final int STATUS_BAD_REQUEST = 400;
    private static final int STATUS_NOT_FOUND = 404;
    private static final String DOCUMENT_MISSING = "document_missing_exception";
    private static final Set<String> PERMANENT_MAPPING_ERRORS = Set.of("illegal_argument_exception", "mapper_parsing_exception");
    private static final String MINIMUM_SHOULD_MATCH = "1";
    private static final char PATH_SEPARATOR = '.';
    /** Default {@code index.max_result_window}: a larger size is refused with HTTP 400. */
    static final int MAX_RESULT_WINDOW = 10_000;
    /** How long a scroll of a lookup beyond {@link #MAX_RESULT_WINDOW} stays open between two pages. */
    private static final Time SCROLL_KEEP_ALIVE = Time.of(time -> time.time("1m"));

    private static final String NESTED_FIELDS_LIMIT_SETTING = "index.mapping.nested_fields.limit";
    /** Nested fields kept free above the beCPG ones: the vectors per aspect, the upstream ones. */
    private static final int NESTED_FIELDS_HEADROOM = 20;

    private final OpenSearchClient client;

    /**
     * @param client the client configured by the upstream indexer
     */
    public OpenSearchEntityDocumentGateway(OpenSearchClient client) {
        this.client = client;
    }

    @Override
    public void putMapping(String index, Map<String, Property> properties) throws IOException {
        PutMappingRequest request = PutMappingRequest.of(builder -> builder.index(index).properties(properties));
        try {
            client.indices().putMapping(request);
        } catch (OpenSearchException e) {
            if (isPermanentRejection(e)) {
                throw new EntityMappingRejectedException("Mapping of the beCPG entity fields refused by " + index, e);
            }
            throw new IOException("Mapping of the beCPG entity fields failed with status " + e.status() + ", will be retried", e);
        }
    }

    @Override
    public Map<String, Map<String, List<String>>> readKeywordFields(String index, Collection<String> documentIds,
            Collection<String> fields) throws IOException {
        if (documentIds.isEmpty()) {
            return Map.of();
        }
        MgetRequest request = MgetRequest.of(builder -> builder.index(index).ids(new ArrayList<>(documentIds))
                .sourceIncludes(new ArrayList<>(fields)));
        MgetResponse<JsonData> response = client.mget(request, JsonData.class);
        return keywordFieldsByDocument(response.docs(), fields);
    }

    @Override
    public List<String> findReferencing(String index, Collection<String> fields, Collection<String> values, int limit)
            throws IOException {
        if (fields.isEmpty() || values.isEmpty() || limit <= 0) {
            return List.of();
        }
        return searchIds(index, referencingQuery(fields, values), limit);
    }

    @Override
    public List<String> findByNestedValues(String index, Collection<String> fieldPaths, Collection<String> values, int limit)
            throws IOException {
        if (fieldPaths.isEmpty() || values.isEmpty() || limit <= 0) {
            return List.of();
        }
        return searchIds(index, nestedValuesQuery(fieldPaths, values), limit);
    }

    @Override
    public void ensureNestedFieldsLimit(String index, int nestedFields) throws IOException {
        long wanted = (long) nestedFields + NESTED_FIELDS_HEADROOM;
        GetIndicesSettingsRequest request = GetIndicesSettingsRequest.of(builder -> builder.index(index).includeDefaults(true)
                .name(NESTED_FIELDS_LIMIT_SETTING));
        long current = Long.MAX_VALUE;
        for (IndexState state : client.indices().getSettings(request).result().values()) {
            current = Math.min(current, Math.max(nestedLimitOf(state.settings()), nestedLimitOf(state.defaults())));
        }
        if (current != Long.MAX_VALUE && current >= wanted) {
            return;
        }
        client.indices().putSettings(builder -> builder.index(index)
                .settings(settings -> settings.mapping(mapping -> mapping.nestedFields(limit -> limit.limit(wanted)))));
        LOGGER.info("Raised index.mapping.nested_fields.limit of {} to {} for {} nested fields", index, wanted, nestedFields);
    }

    private static long nestedLimitOf(IndexSettings settings) {
        if (settings == null) {
            return 0;
        }
        long nested = settings.index() == null ? 0 : nestedLimitOf(settings.index());
        if (settings.mapping() != null && settings.mapping().nestedFields() != null
                && settings.mapping().nestedFields().limit() != null) {
            return Math.max(nested, settings.mapping().nestedFields().limit());
        }
        return nested;
    }

    @Override
    public void partialUpdate(String index, Map<String, Map<String, Object>> documents) throws IOException {
        if (documents.isEmpty()) {
            return;
        }
        List<BulkOperation> operations = new ArrayList<>(documents.size());
        for (Map.Entry<String, Map<String, Object>> entry : documents.entrySet()) {
            operations.add(updateOperation(index, entry.getKey(), entry.getValue()));
        }
        BulkResponse response = client.bulk(new BulkRequest.Builder().operations(operations).build());
        if (response.errors()) {
            failOnUpdateErrors(response.items());
        }
    }

    /**
     * Fails when an update failed for an existing document, so the chunk is retried; a missing document (not indexed, excluded type, deleted) is not an error.
     *
     * @param items the bulk response items
     * @throws IOException if an item failed for another reason than a missing document
     */
    static void failOnUpdateErrors(List<BulkResponseItem> items) throws IOException {
        List<String> failures = new ArrayList<>();
        for (BulkResponseItem item : items) {
            if (item.error() != null && !isDocumentMissing(item)) {
                LOGGER.warn("Cannot write the beCPG fields of document {}: {}", item.id(), item.error().reason());
                failures.add(item.id() + " (" + item.error().type() + ")");
            }
        }
        if (!failures.isEmpty()) {
            throw new IOException("Cannot write the beCPG fields of " + String.join(", ", failures));
        }
    }

    /**
     * @param e the error returned by the cluster
     * @return whether the same mapping would be refused again
     */
    static boolean isPermanentRejection(OpenSearchException e) {
        ErrorCause error = e.error();
        return e.status() == STATUS_BAD_REQUEST && error != null && PERMANENT_MAPPING_ERRORS.contains(error.type());
    }

    /**
     * @param items the multi-get items
     * @param fields the fields read
     * @return the values of the fields present, by document found
     * @throws IOException if an item failed, so a document is never compared with unknown values
     */
    static Map<String, Map<String, List<String>>> keywordFieldsByDocument(List<MultiGetResponseItem<JsonData>> items,
            Collection<String> fields) throws IOException {
        Map<String, Map<String, List<String>>> valuesByDocument = new HashMap<>();
        for (MultiGetResponseItem<JsonData> item : items) {
            if (item.isFailure()) {
                throw new IOException("Cannot read the beCPG fields of document " + item.failure().id());
            }
            if (item.result().found() && item.result().source() != null) {
                valuesByDocument.put(item.result().id(), keywordFieldsOf(item.result().source().toJson(), fields));
            }
        }
        return valuesByDocument;
    }

    /**
     * @param source the filtered source of a document
     * @param fields the fields read
     * @return the string values of the fields present in the source, a single value read as a one-element list
     */
    static Map<String, List<String>> keywordFieldsOf(JsonValue source, Collection<String> fields) {
        Map<String, List<String>> values = new HashMap<>();
        if (source instanceof JsonObject object) {
            for (String field : fields) {
                if (object.containsKey(field)) {
                    values.put(field, stringsOf(object.get(field)));
                }
            }
        }
        return values;
    }

    private static List<String> stringsOf(JsonValue value) {
        List<String> strings = new ArrayList<>();
        if (value instanceof JsonArray array) {
            for (JsonValue element : array) {
                if (element instanceof JsonString string) {
                    strings.add(string.getString());
                }
            }
        } else if (value instanceof JsonString string) {
            strings.add(string.getString());
        }
        return strings;
    }

    /**
     * @param fieldPaths the full paths of the nested keyword sub-fields, {@code <nested path>.<sub-field>}
     * @param values the values looked for
     * @return one {@code nested} {@code terms} clause per nested path, any of them matching
     */
    static Query nestedValuesQuery(Collection<String> fieldPaths, Collection<String> values) {
        List<FieldValue> termValues = fieldValues(values);
        List<Query> clauses = new ArrayList<>();
        for (String fieldPath : fieldPaths) {
            String nestedPath = fieldPath.substring(0, fieldPath.lastIndexOf(PATH_SEPARATOR));
            Query terms = Query.of(query -> query.terms(t -> t.field(fieldPath).terms(list -> list.value(termValues))));
            clauses.add(Query.of(query -> query.nested(nested -> nested.path(nestedPath).query(terms))));
        }
        return anyOf(clauses);
    }

    /**
     * Searches document ids: one search within {@code max_result_window}, a scroll by pages of that size beyond it.
     */
    private List<String> searchIds(String index, Query query, int limit) throws IOException {
        boolean scrolled = limit > MAX_RESULT_WINDOW;
        SearchRequest request = SearchRequest.of(builder -> {
            builder.index(index).size(Math.min(limit, MAX_RESULT_WINDOW)).source(source -> source.fetch(false)).query(query);
            return scrolled ? builder.scroll(SCROLL_KEEP_ALIVE) : builder;
        });
        SearchResponse<JsonData> response = client.search(request, JsonData.class);
        List<String> ids = new ArrayList<>();
        addIds(response.hits().hits(), ids, limit);
        if (scrolled) {
            scrollIds(response.scrollId(), ids, limit);
        }
        return ids;
    }

    /**
     * Reads the next pages of a scroll while each page is full and the limit is not reached, then clears it.
     */
    private void scrollIds(String firstScrollId, List<String> ids, int limit) throws IOException {
        String scrollId = firstScrollId;
        try {
            boolean pageFull = ids.size() == MAX_RESULT_WINDOW;
            while (pageFull && scrollId != null && ids.size() < limit) {
                String current = scrollId;
                ScrollResponse<JsonData> page = client.scroll(
                        ScrollRequest.of(builder -> builder.scrollId(current).scroll(SCROLL_KEEP_ALIVE)), JsonData.class);
                scrollId = page.scrollId();
                pageFull = page.hits().hits().size() == MAX_RESULT_WINDOW;
                addIds(page.hits().hits(), ids, limit);
            }
        } finally {
            clearScroll(scrollId);
        }
    }

    private void clearScroll(String scrollId) {
        if (scrollId == null) {
            return;
        }
        try {
            client.clearScroll(ClearScrollRequest.of(builder -> builder.scrollId(scrollId)));
        } catch (IOException | OpenSearchException e) {
            LOGGER.debug("Cannot clear the scroll of a referencing lookup: {}", e.getMessage());
        }
    }

    private static void addIds(List<Hit<JsonData>> hits, List<String> ids, int limit) {
        for (Hit<JsonData> hit : hits) {
            if (ids.size() >= limit) {
                return;
            }
            ids.add(hit.id());
        }
    }

    private static List<FieldValue> fieldValues(Collection<String> values) {
        List<FieldValue> terms = new ArrayList<>();
        for (String value : values) {
            terms.add(FieldValue.of(value));
        }
        return terms;
    }

    private static Query anyOf(List<Query> clauses) {
        return Query.of(query -> query.bool(bool -> bool.should(clauses).minimumShouldMatch(MINIMUM_SHOULD_MATCH)));
    }

    private static Query referencingQuery(Collection<String> fields, Collection<String> values) {
        List<FieldValue> terms = fieldValues(values);
        List<Query> clauses = new ArrayList<>();
        for (String field : fields) {
            clauses.add(Query.of(query -> query.terms(t -> t.field(field).terms(list -> list.value(terms)))));
        }
        return anyOf(clauses);
    }

    private static boolean isDocumentMissing(BulkResponseItem item) {
        return item.status() == STATUS_NOT_FOUND || DOCUMENT_MISSING.equals(item.error().type());
    }

    private static BulkOperation updateOperation(String index, String documentId, Map<String, Object> fields) {
        return new BulkOperation.Builder().update(new UpdateOperation.Builder<Object>()
                .index(index)
                .id(documentId)
                .retryOnConflict(RETRY_ON_CONFLICT)
                .document(fields)
                .build())
                .build();
    }
}
