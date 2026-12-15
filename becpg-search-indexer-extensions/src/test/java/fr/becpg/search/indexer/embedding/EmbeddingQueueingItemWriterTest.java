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
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.io.Serializable;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;

import org.alfresco.reindexing.model.ReindexingEvent;
import org.alfresco.repo.event.v1.model.EventData;
import org.alfresco.repo.event.v1.model.EventType;
import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.RepoEvent;

class EmbeddingQueueingItemWriterTest {

    @SuppressWarnings("unchecked")
    private final ItemWriter<ReindexingEvent> delegate = mock(ItemWriter.class);
    private final EmbeddingQueue queue = new EmbeddingQueue(10, 0);
    private final EmbeddingQueueingItemWriter writer = new EmbeddingQueueingItemWriter(delegate, queue, Set.of("bcpg:finishedProduct"));

    @Test
    void queuesTheLiveEntitiesAfterTheUpstreamWrite() throws Exception {
        Chunk<ReindexingEvent> chunk = new Chunk<>(List.of(event("u1", EventType.NODE_UPDATED, "bcpg:finishedProduct"),
                event("u2", EventType.NODE_CREATED, "cm:content"), event("u3", EventType.NODE_DELETED, "bcpg:finishedProduct")));

        writer.write(chunk);

        InOrder order = inOrder(delegate);
        order.verify(delegate).write(chunk);
        assertThat(queue.poll(10, 0)).containsExactly("u1");
    }

    @Test
    void disabledQueueLeavesTheIndexingUnchanged() throws Exception {
        queue.disable();
        Chunk<ReindexingEvent> chunk = new Chunk<>(List.of(event("u1", EventType.NODE_UPDATED, "bcpg:finishedProduct")));

        writer.write(chunk);

        assertThat(writer.getDelegate()).isSameAs(delegate);
        assertThat(queue.size()).isZero();
    }

    private static ReindexingEvent event(String uuid, EventType type, String nodeType) {
        NodeResource resource = NodeResource.builder().setId(uuid).setNodeType(nodeType)
                .setProperties(new HashMap<String, Serializable>()).build();
        RepoEvent<EventData<NodeResource>> repoEvent = RepoEvent.<EventData<NodeResource>> builder()
                .setData(EventData.<NodeResource> builder().setResource(resource).build())
                .setType(type.getType())
                .setId("reindex")
                .setTime(ZonedDateTime.now())
                .build();
        return ReindexingEvent.builder().withRepoEvent(repoEvent).withNodeDbId(1L).build();
    }
}
