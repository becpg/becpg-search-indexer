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
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Texts built by the repository from the aspects configured on its AI channel ({@code POST
 * /service/api/solr/becpg/embedding-texts}, search shared secret, as the model and content calls of the indexer): one
 * text per aspect, the whole text being the aspect texts one after the other, cut at {@code maxTextLength}.
 */
public class RepositoryTextSource implements EntityTextSource {

    static final String TEXTS_PATH = "/service/api/solr/becpg/embedding-texts";

    private static final String SECRET_HEADER = "X-Alfresco-Search-Secret";
    private static final String NODE_REF_PREFIX = "workspace://SpacesStore/";
    private static final int HTTP_OK = 200;
    private static final int HTTP_SERVER_ERROR = 500;
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    private final HttpClient httpClient;
    private final URI textsUri;
    private final String sharedSecret;
    private final Duration timeout;
    private final int maxTextLength;

    /**
     * @param httpClient the HTTP client
     * @param repositoryUrl the repository base URL ({@code http://host:8080/alfresco})
     * @param sharedSecret the search shared secret, sent when not blank
     * @param timeout the timeout of each request
     * @param maxTextLength the maximum number of characters of the whole text
     */
    public RepositoryTextSource(HttpClient httpClient, String repositoryUrl, String sharedSecret, Duration timeout, int maxTextLength) {
        this.httpClient = httpClient;
        this.textsUri = URI.create(repositoryUrl.trim().replaceAll("/+$", "") + TEXTS_PATH);
        this.sharedSecret = sharedSecret == null ? "" : sharedSecret.trim();
        this.timeout = timeout;
        this.maxTextLength = maxTextLength;
    }

    @Override
    public Map<String, EntityTexts> texts(String index, Collection<String> documentIds) throws IOException {
        if (documentIds.isEmpty()) {
            return Map.of();
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(textsUri).timeout(timeout).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody(documentIds)));
        if (!sharedSecret.isEmpty()) {
            builder.header(SECRET_HEADER, sharedSecret);
        }
        HttpResponse<String> response;
        try {
            response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while reading the embedding texts", e);
        }
        if (response.statusCode() >= HTTP_SERVER_ERROR) {
            throw new IOException("HTTP " + response.statusCode() + " from the repository " + TEXTS_PATH + ", will be retried");
        }
        if (response.statusCode() != HTTP_OK) {
            throw new EmbeddingRejectedException("HTTP " + response.statusCode() + " from the repository " + TEXTS_PATH
                    + ": check alfresco.content.transform.sharedSecret and that the repository has the embedding texts script");
        }
        return parse(response.body(), maxTextLength);
    }

    static String requestBody(Collection<String> documentIds) {
        ObjectNode body = JSON_MAPPER.createObjectNode();
        ArrayNode nodeRefs = body.putArray("nodeRefs");
        documentIds.forEach(id -> nodeRefs.add(NODE_REF_PREFIX + id));
        return body.toString();
    }

    static Map<String, EntityTexts> parse(String json, int maxTextLength) throws IOException {
        JsonNode items = JSON_MAPPER.readTree(json).path("items");
        if (!items.isArray()) {
            throw new IOException("Unexpected embedding texts answer: no items array");
        }
        Map<String, EntityTexts> texts = new LinkedHashMap<>();
        for (JsonNode item : items) {
            String nodeRef = item.path("nodeRef").asText();
            List<EntityTexts.AspectText> aspects = new ArrayList<>();
            StringBuilder whole = new StringBuilder();
            for (JsonNode aspect : item.path("aspects")) {
                String text = aspect.path("text").asText("").strip();
                if (!text.isEmpty()) {
                    aspects.add(new EntityTexts.AspectText(aspect.path("name").asText(), text));
                    whole.append(whole.length() == 0 ? "" : "\n").append(text);
                }
            }
            if (!aspects.isEmpty()) {
                String all = whole.length() > maxTextLength ? whole.substring(0, maxTextLength) : whole.toString();
                texts.put(nodeRef.substring(nodeRef.lastIndexOf('/') + 1), new EntityTexts(all, aspects));
            }
        }
        return texts;
    }
}
