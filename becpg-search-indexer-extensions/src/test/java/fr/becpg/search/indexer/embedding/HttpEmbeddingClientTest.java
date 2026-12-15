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

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.Test;

class HttpEmbeddingClientTest {

    @Test
    void sendsTheTextsAndReadsTheVectorsInOrder() throws IOException {
        assertThat(HttpEmbeddingClient.requestBody(List.of("a", "b\"c"))).isEqualTo("{\"texts\":[\"a\",\"b\\\"c\"]}");

        EmbeddingBatch batch = HttpEmbeddingClient.parseBatch("{\"model\":\"m1\",\"dimension\":2,\"vectors\":[[1.0,0.5],[0,2]]}");

        assertThat(batch.model()).isEqualTo("m1");
        assertThat(batch.vectors()).hasSize(2);
        assertThat(batch.vectors().get(0)).containsExactly(1.0f, 0.5f);
    }

    @Test
    void anUnexpectedAnswerIsATransientFailure() {
        assertThrows(IOException.class, () -> HttpEmbeddingClient.parseBatch("{\"error\":\"x\"}"));
    }

    @Test
    void serverErrorsAreRetriedAndClientErrorsAreNot() {
        assertDoesNotThrow(() -> HttpEmbeddingClient.checkStatus(200));
        assertThrows(IOException.class, () -> HttpEmbeddingClient.checkStatus(503));
        assertThrows(IOException.class, () -> HttpEmbeddingClient.checkStatus(429));
        assertThrows(EmbeddingRejectedException.class, () -> HttpEmbeddingClient.checkStatus(401));
    }
}
