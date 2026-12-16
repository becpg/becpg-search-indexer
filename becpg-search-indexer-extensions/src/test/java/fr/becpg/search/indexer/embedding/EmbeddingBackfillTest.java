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
package fr.becpg.search.indexer.embedding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import jakarta.json.JsonObject;

import org.junit.jupiter.api.Test;

class EmbeddingBackfillTest {

    @Test
    void queuesEveryPageOfTheEntityTypes() throws Exception {
        EmbeddingQueue queue = new EmbeddingQueue(10, 0);
        LabelSourceGateway gateway = new LabelSourceGateway() {

            @Override
            public Map<String, JsonObject> readSources(String index, Collection<String> ids, Collection<String> includes) {
                return Map.of();
            }

            @Override
            public void scanIds(String index, Collection<String> types, int pageSize, PageConsumer consumer)
                    throws InterruptedException {
                assertThat(types).containsExactly("bcpg:rawMaterial");
                consumer.accept(List.of("a", "b"));
                consumer.accept(List.of("c"));
            }
        };
        EmbeddingBackfill backfill = new EmbeddingBackfill(gateway, queue, () -> "alfresco", List.of("bcpg:rawMaterial"));

        backfill.run();

        assertThat(backfill.offeredCount()).isEqualTo(3);
        assertThat(queue.poll(10, 0)).containsExactly("a", "b", "c");
    }

    @Test
    void doesNotStartOnADisabledQueue() {
        EmbeddingQueue queue = new EmbeddingQueue(10, 0);
        queue.disable();

        assertThat(new EmbeddingBackfill(null, queue, () -> "alfresco", List.of()).start()).isFalse();
    }
}
