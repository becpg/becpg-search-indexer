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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

class RepositoryModelClientTest {

    private static final String DIFFS = """
            {"diffs":[{"name":"{http://www.bcpg.fr/model/becpg/1.0}bcpgmodel","type":"NEW","oldChecksum":null,"newChecksum":42},
            {"name":"{http://old}model","type":"REMOVED","oldChecksum":7,"newChecksum":null}]}
            """;

    private final List<String> requests = new ArrayList<>();
    private HttpServer server;
    private RepositoryModelClient client;

    @BeforeEach
    void startRepository() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/alfresco/service/api/solr/", this::answer);
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/alfresco/";
        client = new RepositoryModelClient(HttpClient.newHttpClient(), url, "s3cret", Duration.ofSeconds(5));
    }

    @AfterEach
    void stopRepository() {
        server.stop(0);
    }

    @Test
    void readsTheModelDiffsWithTheSharedSecret() throws IOException {
        List<ModelDiff> diffs = client.modelsDiff(Map.of());

        assertThat(diffs).containsExactly(new ModelDiff("{http://www.bcpg.fr/model/becpg/1.0}bcpgmodel", "NEW", 42L),
                new ModelDiff("{http://old}model", "REMOVED", null));
        assertThat(requests).containsExactly("POST /alfresco/service/api/solr/modelsdiff s3cret {\"models\":[]}");
    }

    @Test
    void readsOneModelByItsEncodedQName() throws IOException {
        String xml = client.modelXml("{http://www.bcpg.fr/model/becpg/1.0}bcpgmodel");

        assertThat(xml).isEqualTo("<model/>");
        assertThat(requests.get(0)).startsWith("GET /alfresco/service/api/solr/model s3cret");
    }

    @Test
    void failsOnAnHttpError() {
        assertThatThrownBy(() -> client.modelXml("missing")).isInstanceOf(IOException.class).hasMessageContaining("HTTP 403");
    }

    @Test
    void sendsTheKnownChecksums() {
        Map<String, Long> known = new LinkedHashMap<>();
        known.put("{u}a", 1L);

        assertThat(RepositoryModelClient.diffRequestBody(known)).isEqualTo("{\"models\":[{\"name\":\"{u}a\",\"checksum\":1}]}");
    }

    @Test
    void refusesAnUnexpectedAnswer() {
        assertThatThrownBy(() -> RepositoryModelClient.parseDiffs("{}")).isInstanceOf(IOException.class);
    }

    private void answer(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String secret = exchange.getRequestHeaders().getFirst(RepositoryModelClient.SECRET_HEADER);
        requests.add(String.join(" ", exchange.getRequestMethod(), exchange.getRequestURI().getPath(), secret, body).trim());
        String query = exchange.getRequestURI().getQuery();
        if (exchange.getRequestURI().getPath().endsWith("modelsdiff")) {
            respond(exchange, 200, DIFFS);
        } else if (query != null && query.equals("modelQName={http://www.bcpg.fr/model/becpg/1.0}bcpgmodel")) {
            respond(exchange, 200, "<model/>");
        } else {
            respond(exchange, 403, "");
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
