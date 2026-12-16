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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;
import jakarta.json.JsonObject;
import jakarta.json.JsonValue;

import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch._types.SortOrder;
import org.opensearch.client.opensearch._types.mapping.DynamicMapping;
import org.opensearch.client.opensearch._types.mapping.Property;
import org.opensearch.client.opensearch._types.mapping.TypeMapping;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch.core.BulkRequest;
import org.opensearch.client.opensearch.core.BulkResponse;
import org.opensearch.client.opensearch.core.CountRequest;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.opensearch.core.SearchResponse;
import org.opensearch.client.opensearch.core.bulk.BulkOperation;
import org.opensearch.client.opensearch.core.bulk.BulkResponseItem;
import org.opensearch.client.opensearch.core.bulk.DeleteOperation;
import org.opensearch.client.opensearch.core.bulk.IndexOperation;
import org.opensearch.client.opensearch.core.search.Hit;
import org.opensearch.client.opensearch.indices.CreateIndexRequest;
import org.opensearch.client.opensearch.indices.ExistsRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link ClosureBacklog} stored in a small OpenSearch index ({@code becpg-closure-backlog} by default), created on the
 * first write with a strict mapping.
 * <p>
 * The document id is {@code <index>|<scope>|<entity id>}: queuing an entity again overwrites its entry (and moves it to
 * the end of the queue), so it is stored once per target index and scope. Entries are read oldest first within
 * {@code max_result_window}, with their {@code seq_no} and {@code primary_term}; the removal is conditional on them, so an
 * entry queued again while the drainer was recomputing it stays for the next run. Thread-safe.
 */
public class OpenSearchClosureBacklog implements ClosureBacklog {

    private static final Logger LOGGER = LoggerFactory.getLogger(OpenSearchClosureBacklog.class);

    static final String FIELD_INDEX = "index";
    static final String FIELD_SCOPE = "scope";
    static final String FIELD_ENTITY_ID = "entityId";
    static final String FIELD_UUID = "uuid";
    static final String FIELD_QUEUED_AT = "queuedAt";
    /** Default {@code index.max_result_window}: a larger size is refused with HTTP 400. */
    static final int MAX_RESULT_WINDOW = 10_000;

    private static final String ID_SEPARATOR = "|";
    private static final int STATUS_NOT_FOUND = 404;
    private static final int STATUS_CONFLICT = 409;
    private static final String ALREADY_EXISTS = "resource_already_exists_exception";
    private static final String AUTO_EXPAND_REPLICAS = "0-1";
    private static final int SHARDS = 1;

    private final OpenSearchClient client;
    private final String backlogIndex;
    private final BacklogSettings settings;
    private final AtomicBoolean indexReady = new AtomicBoolean();

    /**
     * @param bulkSize the maximum number of entries written by one bulk
     * @param clock the time source of {@code queuedAt}
     */
    public record BacklogSettings(int bulkSize, LongSupplier clock) {
    }

    /**
     * @param client the client configured by the upstream indexer
     * @param backlogIndex the name of the backlog index
     * @param settings the bulk size and clock
     */
    public OpenSearchClosureBacklog(OpenSearchClient client, String backlogIndex, BacklogSettings settings) {
        this.client = client;
        this.backlogIndex = backlogIndex;
        this.settings = settings;
    }

    @Override
    public void add(String index, ClosureScope scope, Collection<EntityNode> nodes) throws IOException {
        if (nodes.isEmpty()) {
            return;
        }
        ensureIndex();
        long queuedAt = settings.clock().getAsLong();
        for (List<EntityNode> partition : Partitions.of(nodes, settings.bulkSize())) {
            List<BulkOperation> operations = new ArrayList<>(partition.size());
            for (EntityNode node : partition) {
                operations.add(indexOperation(index, scope, node, queuedAt));
            }
            failOnErrors(client.bulk(new BulkRequest.Builder().operations(operations).build()), false);
        }
    }

    @Override
    public List<Entry> next(String index, int limit) throws IOException {
        int size = Math.min(limit, MAX_RESULT_WINDOW);
        if (size <= 0) {
            return List.of();
        }
        SearchRequest request = SearchRequest.of(builder -> builder.index(backlogIndex).size(size).seqNoPrimaryTerm(true)
                .query(ofIndex(index)).sort(sort -> sort.field(field -> field.field(FIELD_QUEUED_AT).order(SortOrder.Asc))));
        try {
            return entriesOf(client.search(request, JsonData.class));
        } catch (OpenSearchException e) {
            rethrowUnlessMissing(e);
            return List.of();
        }
    }

    @Override
    public void remove(Collection<Entry> entries) throws IOException {
        if (entries.isEmpty()) {
            return;
        }
        for (List<Entry> partition : Partitions.of(entries, settings.bulkSize())) {
            List<BulkOperation> operations = new ArrayList<>(partition.size());
            for (Entry entry : partition) {
                operations.add(deleteOperation(entry));
            }
            failOnErrors(client.bulk(new BulkRequest.Builder().operations(operations).build()), true);
        }
    }

    @Override
    public long size(String index) throws IOException {
        try {
            return client.count(CountRequest.of(builder -> builder.index(backlogIndex).query(ofIndex(index)))).count();
        } catch (OpenSearchException e) {
            rethrowUnlessMissing(e);
            return 0;
        }
    }

    /**
     * @param index the target index or alias name
     * @param scope the closure scope
     * @param entityId the database id of the entity
     * @return the id of its backlog document
     */
    static String documentIdOf(String index, ClosureScope scope, long entityId) {
        return String.join(ID_SEPARATOR, index, scope.name(), Long.toString(entityId));
    }

    /**
     * @param index the target index or alias name
     * @param scope the closure scope
     * @param node the entity
     * @param queuedAt when it is queued
     * @return the source of its backlog document
     */
    static Map<String, Object> sourceOf(String index, ClosureScope scope, EntityNode node, long queuedAt) {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put(FIELD_INDEX, index);
        source.put(FIELD_SCOPE, scope.name());
        source.put(FIELD_ENTITY_ID, node.id());
        source.put(FIELD_UUID, node.uuid());
        source.put(FIELD_QUEUED_AT, queuedAt);
        return source;
    }

    /**
     * @param source the source of a backlog document
     * @param version the version read with it
     * @return the entry
     */
    static Entry entryOf(JsonObject source, Version version) {
        EntityNode node = new EntityNode(source.getJsonNumber(FIELD_ENTITY_ID).longValue(), source.getString(FIELD_UUID));
        return new Entry(source.getString(FIELD_INDEX), ClosureScope.valueOf(source.getString(FIELD_SCOPE)), node,
                source.getJsonNumber(FIELD_QUEUED_AT).longValue(), version);
    }

    /**
     * @return the strict mapping of the backlog index
     */
    static TypeMapping mapping() {
        Property keyword = Property.of(property -> property.keyword(field -> field));
        Property number = Property.of(property -> property.long_(field -> field));
        return TypeMapping.of(mapping -> mapping.dynamic(DynamicMapping.Strict).properties(FIELD_INDEX, keyword)
                .properties(FIELD_SCOPE, keyword).properties(FIELD_ENTITY_ID, number).properties(FIELD_UUID, keyword)
                .properties(FIELD_QUEUED_AT, number));
    }

    /**
     * Fails when a bulk item failed; on a removal, a missing entry or one queued again since it was read is not an error.
     *
     * @param response the bulk response
     * @param removal whether the bulk removes entries
     * @throws IOException if an item failed
     */
    static void failOnErrors(BulkResponse response, boolean removal) throws IOException {
        if (!response.errors()) {
            return;
        }
        List<String> failures = new ArrayList<>();
        for (BulkResponseItem item : response.items()) {
            if (item.error() != null && !(removal && isKeptOnRemoval(item))) {
                failures.add(item.id() + " (" + item.error().type() + ")");
            }
        }
        if (!failures.isEmpty()) {
            throw new IOException("Closure backlog write failed for " + String.join(", ", failures));
        }
    }

    private static boolean isKeptOnRemoval(BulkResponseItem item) {
        return item.status() == STATUS_NOT_FOUND || item.status() == STATUS_CONFLICT;
    }

    private void ensureIndex() throws IOException {
        if (indexReady.get()) {
            return;
        }
        if (!client.indices().exists(ExistsRequest.of(builder -> builder.index(backlogIndex))).value()) {
            createIndex();
        }
        indexReady.set(true);
    }

    private void createIndex() throws IOException {
        CreateIndexRequest request = CreateIndexRequest.of(builder -> builder.index(backlogIndex).mappings(mapping())
                .settings(index -> index.numberOfShards(SHARDS).autoExpandReplicas(AUTO_EXPAND_REPLICAS)));
        try {
            client.indices().create(request);
            LOGGER.info("Created the closure backlog index {}", backlogIndex);
        } catch (OpenSearchException e) {
            if (e.error() == null || !ALREADY_EXISTS.equals(e.error().type())) {
                throw e;
            }
        }
    }

    private BulkOperation indexOperation(String index, ClosureScope scope, EntityNode node, long queuedAt) {
        return new BulkOperation.Builder().index(new IndexOperation.Builder<Object>().index(backlogIndex)
                .id(documentIdOf(index, scope, node.id())).document(sourceOf(index, scope, node, queuedAt)).build()).build();
    }

    private BulkOperation deleteOperation(Entry entry) {
        DeleteOperation.Builder delete = new DeleteOperation.Builder().index(backlogIndex)
                .id(documentIdOf(entry.index(), entry.scope(), entry.node().id()));
        if (entry.version().isKnown()) {
            delete.ifSeqNo(entry.version().seqNo()).ifPrimaryTerm(entry.version().primaryTerm());
        }
        return new BulkOperation.Builder().delete(delete.build()).build();
    }

    private static Query ofIndex(String index) {
        return Query.of(query -> query.term(term -> term.field(FIELD_INDEX).value(FieldValue.of(index))));
    }

    private static List<Entry> entriesOf(SearchResponse<JsonData> response) {
        List<Entry> entries = new ArrayList<>();
        for (Hit<JsonData> hit : response.hits().hits()) {
            JsonValue source = hit.source() == null ? null : hit.source().toJson();
            if (source instanceof JsonObject object) {
                entries.add(entryOf(object, versionOf(hit)));
            }
        }
        return entries;
    }

    private static Version versionOf(Hit<JsonData> hit) {
        if (hit.seqNo() == null || hit.primaryTerm() == null) {
            return Version.NONE;
        }
        return new Version(hit.seqNo(), hit.primaryTerm());
    }

    /**
     * The backlog index does not exist before the first entry: nothing is queued.
     *
     * @param e the error returned by the cluster
     */
    private static void rethrowUnlessMissing(OpenSearchException e) {
        if (e.status() != STATUS_NOT_FOUND) {
            throw e;
        }
    }
}
