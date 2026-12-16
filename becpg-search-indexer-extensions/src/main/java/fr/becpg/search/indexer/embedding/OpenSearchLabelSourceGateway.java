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
package fr.becpg.search.indexer.embedding;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.json.JsonObject;
import jakarta.json.JsonValue;

import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.opensearch._types.Time;
import org.opensearch.client.opensearch.core.MgetRequest;
import org.opensearch.client.opensearch.core.MgetResponse;
import org.opensearch.client.opensearch.core.ScrollRequest;
import org.opensearch.client.opensearch.core.ScrollResponse;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.opensearch.core.SearchResponse;
import org.opensearch.client.opensearch.core.mget.MultiGetResponseItem;
import org.opensearch.client.opensearch.core.search.Hit;

/**
 * {@link LabelSourceGateway} on the OpenSearch client of the indexer.
 */
public class OpenSearchLabelSourceGateway implements LabelSourceGateway {

    private static final String TYPE_FIELD = "TYPE";
    private static final String KEEP_ALIVE = "5m";

    private final OpenSearchClient client;

    /**
     * @param client the upstream search engine client
     */
    public OpenSearchLabelSourceGateway(OpenSearchClient client) {
        this.client = client;
    }

    @Override
    public Map<String, JsonObject> readSources(String index, Collection<String> documentIds, Collection<String> includes)
            throws IOException {
        if (documentIds.isEmpty() || includes.isEmpty()) {
            return Map.of();
        }
        MgetRequest request = MgetRequest.of(builder -> builder.index(index).ids(new ArrayList<>(documentIds))
                .sourceIncludes(new ArrayList<>(includes)));
        MgetResponse<JsonData> response = client.mget(request, JsonData.class);
        Map<String, JsonObject> sources = new HashMap<>();
        for (MultiGetResponseItem<JsonData> item : response.docs()) {
            if (item.isFailure()) {
                throw new IOException("Cannot read the label fields of document " + item.failure().id());
            }
            if (item.result().found() && item.result().source() != null) {
                JsonValue source = item.result().source().toJson();
                if (source instanceof JsonObject object) {
                    sources.put(item.result().id(), object);
                }
            }
        }
        return sources;
    }

    @Override
    public void scanIds(String index, Collection<String> types, int pageSize, PageConsumer consumer)
            throws IOException, InterruptedException {
        List<FieldValue> typeValues = types.stream().map(FieldValue::of).toList();
        SearchRequest request = SearchRequest.of(builder -> builder.index(index).size(pageSize).scroll(Time.of(t -> t.time(KEEP_ALIVE)))
                .source(source -> source.fetch(false))
                .query(query -> query.terms(terms -> terms.field(TYPE_FIELD).terms(list -> list.value(typeValues)))));
        SearchResponse<JsonData> response = client.search(request, JsonData.class);
        String scrollId = response.scrollId();
        List<Hit<JsonData>> hits = response.hits().hits();
        try {
            while (!hits.isEmpty()) {
                consumer.accept(hits.stream().map(Hit::id).toList());
                String currentScroll = scrollId;
                ScrollResponse<JsonData> next = client.scroll(ScrollRequest.of(builder -> builder.scrollId(currentScroll)
                        .scroll(Time.of(t -> t.time(KEEP_ALIVE)))), JsonData.class);
                scrollId = next.scrollId();
                hits = next.hits().hits();
            }
        } finally {
            if (scrollId != null) {
                String lastScroll = scrollId;
                client.clearScroll(builder -> builder.scrollId(lastScroll));
            }
        }
    }
}
