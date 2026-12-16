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

import java.util.List;

import org.junit.jupiter.api.Test;

class EmbeddingQueueTest {

    @Test
    void queuesADocumentOnceAndHandsThemOutOldestFirst() throws InterruptedException {
        EmbeddingQueue queue = new EmbeddingQueue(10, 0);

        queue.offer(List.of("a", "b"));
        queue.offer(List.of("b", "c"));

        assertThat(queue.poll(2, 0)).containsExactly("a", "b");
        assertThat(queue.poll(10, 0)).containsExactly("c");
    }

    @Test
    void fullQueueLeavesTheRestOutWithoutBlockingTheIndexing() throws InterruptedException {
        EmbeddingQueue queue = new EmbeddingQueue(2, 0);

        int left = queue.offer(List.of("a", "b", "c"));

        assertThat(left).isEqualTo(1);
        assertThat(queue.size()).isEqualTo(2);
        assertThat(queue.droppedCount()).isEqualTo(1);
    }

    @Test
    void disabledQueueIsEmptiedAndRefusesEverything() throws InterruptedException {
        EmbeddingQueue queue = new EmbeddingQueue(10, 0);
        queue.offer(List.of("a"));

        queue.disable();

        assertThat(queue.offer(List.of("b"))).isEqualTo(1);
        assertThat(queue.size()).isZero();
    }

    @Test
    void backfillOfferWaitsForRoomInsteadOfLeavingDocumentsOut() throws Exception {
        EmbeddingQueue queue = new EmbeddingQueue(1, 0);
        queue.offer(List.of("a"));
        Thread consumer = new Thread(() -> {
            try {
                Thread.sleep(50);
                queue.poll(1, 0);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        consumer.start();

        int left = queue.offerWaiting(List.of("b"));

        consumer.join();
        assertThat(left).isZero();
        assertThat(queue.poll(1, 0)).containsExactly("b");
    }

    @Test
    void backfillOfferLeavesEverythingOutOnceDisabled() throws InterruptedException {
        EmbeddingQueue queue = new EmbeddingQueue(1, 0);
        queue.disable();

        assertThat(queue.offerWaiting(List.of("a", "b"))).isEqualTo(2);
    }
}
