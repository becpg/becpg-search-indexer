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
package fr.becpg.search.indexer.namespace;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Reads the content models of the repository through the search API the Solr trackers use, authenticated by the same shared secret header as the content text ({@code X-Alfresco-Search-Secret}):
 * <ul>
 * <li>{@code POST <repository>/service/api/solr/modelsdiff} with the known models and their checksums answers which ones are new, changed or removed;</li>
 * <li>{@code GET <repository>/service/api/solr/model?modelQName=<qname>} answers the M2 XML of one model.</li>
 * </ul>
 * No repository change is needed: both web scripts ship with Alfresco and are guarded by its {@code SOLRAuthenticationFilter}.
 */
public class RepositoryModelClient {

    /** Header carrying the search shared secret. */
    static final String SECRET_HEADER = "X-Alfresco-Search-Secret";

    static final String MODELS_DIFF_PATH = "/service/api/solr/modelsdiff";
    static final String MODEL_PATH = "/service/api/solr/model?modelQName=";

    private static final String CONTENT_TYPE = "Content-Type";
    private static final String JSON = "application/json";
    private static final String MODELS = "models";
    private static final String DIFFS = "diffs";
    private static final String NAME = "name";
    private static final String CHECKSUM = "checksum";
    private static final String TYPE = "type";
    private static final String NEW_CHECKSUM = "newChecksum";
    private static final int HTTP_OK = 200;
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    private final HttpClient httpClient;
    private final String repositoryUrl;
    private final String sharedSecret;
    private final Duration timeout;

    /**
     * @param httpClient the HTTP client
     * @param repositoryUrl the repository base URL, context path included ({@code http://host:8080/alfresco})
     * @param sharedSecret the search shared secret, sent when not blank
     * @param timeout the timeout of each request
     */
    public RepositoryModelClient(HttpClient httpClient, String repositoryUrl, String sharedSecret, Duration timeout) {
        this.httpClient = httpClient;
        this.repositoryUrl = stripTrailingSlash(repositoryUrl);
        this.sharedSecret = sharedSecret == null ? "" : sharedSecret.trim();
        this.timeout = timeout;
    }

    /**
     * @param knownChecksums the models already read, by QName
     * @return what changed in the repository since
     * @throws IOException when the repository cannot be read
     */
    public List<ModelDiff> modelsDiff(Map<String, Long> knownChecksums) throws IOException {
        HttpRequest request = request(repositoryUrl + MODELS_DIFF_PATH)
                .header(CONTENT_TYPE, JSON)
                .POST(HttpRequest.BodyPublishers.ofString(diffRequestBody(knownChecksums)))
                .build();
        return parseDiffs(send(request));
    }

    /**
     * @param modelQName the model QName ({@code {uri}localName})
     * @return its M2 XML
     * @throws IOException when the repository cannot be read
     */
    public String modelXml(String modelQName) throws IOException {
        String encoded = URLEncoder.encode(modelQName, StandardCharsets.UTF_8);
        return send(request(repositoryUrl + MODEL_PATH + encoded).GET().build());
    }

    /**
     * @return the repository base URL, for the logs
     */
    public String repositoryUrl() {
        return repositoryUrl;
    }

    /**
     * @param knownChecksums the known models
     * @return the {@code modelsdiff} request body
     */
    static String diffRequestBody(Map<String, Long> knownChecksums) {
        ObjectNode body = JSON_MAPPER.createObjectNode();
        ArrayNode models = body.putArray(MODELS);
        for (Map.Entry<String, Long> known : knownChecksums.entrySet()) {
            models.addObject().put(NAME, known.getKey()).put(CHECKSUM, known.getValue());
        }
        return body.toString();
    }

    /**
     * @param json the {@code modelsdiff} answer
     * @return its entries
     * @throws IOException when it is not the expected JSON
     */
    static List<ModelDiff> parseDiffs(String json) throws IOException {
        JsonNode diffs = JSON_MAPPER.readTree(json).path(DIFFS);
        if (!diffs.isArray()) {
            throw new IOException("Unexpected modelsdiff answer: no diffs array");
        }
        List<ModelDiff> result = new ArrayList<>();
        for (JsonNode diff : diffs) {
            JsonNode checksum = diff.path(NEW_CHECKSUM);
            result.add(new ModelDiff(diff.path(NAME).asText(), diff.path(TYPE).asText(),
                    checksum.isNumber() ? checksum.asLong() : null));
        }
        return result;
    }

    private HttpRequest.Builder request(String url) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(timeout);
        if (!sharedSecret.isEmpty()) {
            builder.header(SECRET_HEADER, sharedSecret);
        }
        return builder;
    }

    private String send(HttpRequest request) throws IOException {
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != HTTP_OK) {
                throw new IOException("HTTP " + response.statusCode() + " from " + request.uri().getPath());
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while reading " + request.uri().getPath(), e);
        }
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
