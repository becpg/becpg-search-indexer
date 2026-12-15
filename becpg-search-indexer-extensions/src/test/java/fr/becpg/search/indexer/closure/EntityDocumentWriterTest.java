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
package fr.becpg.search.indexer.closure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class EntityDocumentWriterTest {

    private final EntityDocumentGateway gateway = mock(EntityDocumentGateway.class);

    @Test
    void sendsBulksOfBoundedSize() throws IOException {
        Map<String, Map<String, Object>> documents = new LinkedHashMap<>();
        documents.put("a", Map.of());
        documents.put("b", Map.of());
        documents.put("c", Map.of());

        new EntityDocumentWriter(gateway, 2).write("alfresco", documents);

        verify(gateway, times(2)).partialUpdate(eq("alfresco"), anyMap());
    }

    @Test
    void failedBulkFailsTheWrite() throws IOException {
        doThrow(new IOException("down")).when(gateway).partialUpdate(eq("alfresco"), anyMap());

        assertThrows(UncheckedIOException.class,
                () -> new EntityDocumentWriter(gateway, 2).write("alfresco", Map.of("a", Map.of())));
    }

    @Test
    void documentsAreKeyedByUuid() {
        Map<String, Map<String, Object>> documents = EntityDocumentWriter.documentsOf(
                List.of(new EntityNode(1L, "u1"), new EntityNode(2L, "u2")), Map.of(1L, Map.of("f", List.of("v"))));

        assertThat(documents).containsOnlyKeys("u1");
        assertThat(documents.get("u1")).containsEntry("f", List.of("v"));
    }

    @Test
    void rejectsANonPositiveBatchSize() {
        assertThrows(IllegalArgumentException.class, () -> new EntityDocumentWriter(gateway, 0));
    }
}
