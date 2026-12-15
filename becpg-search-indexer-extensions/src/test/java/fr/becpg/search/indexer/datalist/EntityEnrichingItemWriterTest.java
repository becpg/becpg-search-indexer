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
package fr.becpg.search.indexer.datalist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.item.ItemWriter;

import org.alfresco.reindexing.model.ReindexingEvent;
import org.alfresco.repo.event.v1.model.EventData;
import org.alfresco.repo.event.v1.model.EventType;
import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.RepoEvent;

import fr.becpg.search.indexer.closure.CascadeBudget;

class EntityEnrichingItemWriterTest {

    private static final String BECPG_URI = "http://www.bcpg.fr/model/becpg/1.0";

    @SuppressWarnings("unchecked")
    private final ItemWriter<ReindexingEvent> delegate = mock(ItemWriter.class);
    private final EntityEnrichment enrichment = mock(EntityEnrichment.class);
    private final ChangedLineRecorder recorder = new ChangedLineRecorder(List.of("bcpg:nutList"), () -> uri -> "bcpg");
    private final CascadeBudget budget = new CascadeBudget(2);
    private final EntityEnrichingItemWriter writer = new EntityEnrichingItemWriter(delegate, enrichment, recorder, budget);

    @Test
    void enrichesAfterTheUpstreamWriteWithTheChangedLines() throws Exception {
        recorder.record(ChangedLineRecorderTest.node(9L, BECPG_URI, "nutList"));
        Chunk<ReindexingEvent> chunk = new Chunk<>(List.of(event(1L, EventType.NODE_UPDATED, "bcpg:finishedProduct"),
                event(2L, EventType.NODE_DELETED, "sys:deleted")));

        writer.write(chunk);

        InOrder order = inOrder(delegate, enrichment);
        order.verify(delegate).write(chunk);
        order.verify(enrichment).enrich(Set.of(1L, 9L));
    }

    @Test
    void transientFailureFailsTheChunkAndKeepsTheLines() {
        recorder.record(ChangedLineRecorderTest.node(9L, BECPG_URI, "nutList"));
        doThrow(new UncheckedIOException(new IOException("down"))).when(enrichment).enrich(anyCollection());

        assertThrows(UncheckedIOException.class, () -> writer.write(new Chunk<>(List.of())));
        assertThat(recorder.drain()).containsExactly(9L);
    }

    @Test
    void otherFailureDoesNotBlockTheIndexing() {
        doThrow(new IllegalStateException("bug")).when(enrichment).enrich(anyCollection());

        assertDoesNotThrow(() -> writer.write(new Chunk<>(List.of(event(1L, EventType.NODE_CREATED, "cm:content")))));
    }

    @Test
    void openingStartsANewCascadeCycle() {
        budget.take(List.of("a", "b"), "test");

        writer.open(new ExecutionContext());

        assertThat(budget.remaining()).isEqualTo(2);
    }

    @Test
    void onlyLiveNodeEventsAreEnriched() {
        assertThat(EntityEnrichingItemWriter.isLiveNode(event(1L, EventType.NODE_CREATED, "cm:content"))).isTrue();
        assertThat(EntityEnrichingItemWriter.isLiveNode(event(1L, EventType.NODE_DELETED, "sys:deleted"))).isFalse();
        assertThat(EntityEnrichingItemWriter.isLiveNode(event(null, EventType.NODE_UPDATED, "cm:content"))).isFalse();
    }

    @Test
    void streamCallbacksReachTheDelegateWriterOnlyWhenItIsAStream() {
        assertDoesNotThrow(() -> {
            writer.update(new ExecutionContext());
            writer.close();
        });
        assertThat(writer.getDelegate()).isSameAs(delegate);
    }

    private static ReindexingEvent event(Long nodeDbId, EventType type, String nodeType) {
        NodeResource resource = NodeResource.builder().setId("u" + nodeDbId).setNodeType(nodeType)
                .setProperties(new HashMap<String, Serializable>()).build();
        RepoEvent<EventData<NodeResource>> repoEvent = RepoEvent.<EventData<NodeResource>> builder()
                .setData(EventData.<NodeResource> builder().setResource(resource).build())
                .setType(type.getType())
                .setId("reindex")
                .setTime(ZonedDateTime.now())
                .build();
        return ReindexingEvent.builder().withRepoEvent(repoEvent).withNodeDbId(nodeDbId).build();
    }
}
