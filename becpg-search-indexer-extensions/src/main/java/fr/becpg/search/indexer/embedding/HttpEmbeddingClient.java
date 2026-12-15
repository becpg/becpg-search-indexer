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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * {@link EmbeddingClient} calling {@code POST <becpg-ai>/internal/ai/embed}.
 * <p>
 * The request is {@code {"texts": [...]}}, the answer {@code {"model", "dimension", "vectors"}}. becpg-ai authenticates
 * the indexer with its service token ({@code ai.internal.auth.token}), sent as the whole {@code Authorization} header
 * value like the other service-to-service calls of becpg-ai. A 5xx, a 429 or a network failure is transient
 * ({@link IOException}); any other non-200 status refuses the batch for good.
 */
public class HttpEmbeddingClient implements EmbeddingClient {

    static final String EMBED_PATH = "/internal/ai/embed";

    private static final String AUTHORIZATION = "Authorization";
    private static final String CONTENT_TYPE = "Content-Type";
    private static final String JSON = "application/json";
    private static final String TEXTS = "texts";
    private static final String MODEL = "model";
    private static final String DIMENSION = "dimension";
    private static final String VECTORS = "vectors";
    private static final String TRAILING_SLASHES = "/+$";
    private static final int HTTP_OK = 200;
    private static final int HTTP_TOO_MANY_REQUESTS = 429;
    private static final int HTTP_SERVER_ERROR = 500;
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    private final HttpClient httpClient;
    private final URI embedUri;
    private final String token;
    private final Duration timeout;

    /**
     * @param httpClient the HTTP client
     * @param aiUrl the becpg-ai base URL
     * @param token the becpg-ai service token, not sent when blank
     * @param timeout the timeout of one request
     */
    public HttpEmbeddingClient(HttpClient httpClient, String aiUrl, String token, Duration timeout) {
        this.httpClient = httpClient;
        this.embedUri = URI.create(aiUrl.trim().replaceAll(TRAILING_SLASHES, "") + EMBED_PATH);
        this.token = token == null ? "" : token.trim();
        this.timeout = timeout;
    }

    @Override
    public EmbeddingBatch embed(List<String> texts) throws IOException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(embedUri).timeout(timeout).header(CONTENT_TYPE, JSON)
                .POST(HttpRequest.BodyPublishers.ofString(requestBody(texts)));
        if (!token.isEmpty()) {
            builder.header(AUTHORIZATION, token);
        }
        HttpResponse<String> response = send(builder.build());
        checkStatus(response.statusCode());
        return parseBatch(response.body());
    }

    /**
     * @param texts the texts
     * @return the request body
     */
    static String requestBody(List<String> texts) {
        ObjectNode body = JSON_MAPPER.createObjectNode();
        ArrayNode array = body.putArray(TEXTS);
        texts.forEach(array::add);
        return body.toString();
    }

    /**
     * @param json the answer of becpg-ai
     * @return the vectors
     * @throws IOException if it is not the expected JSON
     */
    static EmbeddingBatch parseBatch(String json) throws IOException {
        JsonNode root = JSON_MAPPER.readTree(json);
        JsonNode vectors = root.path(VECTORS);
        if (!vectors.isArray() || !root.path(MODEL).isTextual()) {
            throw new IOException("Unexpected embedding answer: no model or no vectors array");
        }
        List<float[]> parsed = new ArrayList<>(vectors.size());
        for (JsonNode vector : vectors) {
            float[] components = new float[vector.size()];
            for (int i = 0; i < components.length; i++) {
                components[i] = (float) vector.get(i).asDouble();
            }
            parsed.add(components);
        }
        return new EmbeddingBatch(root.path(MODEL).asText(), root.path(DIMENSION).asInt(), parsed);
    }

    /**
     * @param status the HTTP status of the answer
     * @throws IOException if the failure is transient
     * @throws EmbeddingRejectedException if becpg-ai refused the batch for good
     */
    static void checkStatus(int status) throws IOException {
        if (status == HTTP_OK) {
            return;
        }
        if (status >= HTTP_SERVER_ERROR || status == HTTP_TOO_MANY_REQUESTS) {
            throw new IOException("HTTP " + status + " from becpg-ai " + EMBED_PATH + ", will be retried");
        }
        throw new EmbeddingRejectedException("HTTP " + status + " from becpg-ai " + EMBED_PATH);
    }

    private HttpResponse<String> send(HttpRequest request) throws IOException {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while calling becpg-ai " + EMBED_PATH, e);
        }
    }
}
