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
package fr.becpg.search.indexer.assoc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.item.ItemStreamWriter;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.beans.factory.ObjectProvider;

import org.alfresco.elasticsearch.shared.ElasticsearchConstants;
import org.alfresco.reindexing.model.ReindexingEvent;

class AssociationEnrichingItemWriterTest {

    private final AssociationEnricher enricher = mock(AssociationEnricher.class);
    private final StaleAssociationCleaner cleaner = mock(StaleAssociationCleaner.class);

    @Test
    void removesStaleFieldsThenWritesTheEnrichedChunk() throws Exception {
        ItemWriter<ReindexingEvent> delegate = mockWriter();
        ReindexingEvent original = mock(ReindexingEvent.class);
        ReindexingEvent enriched = mock(ReindexingEvent.class);
        Map<String, Set<String>> stale = Map.of("doc", Set.of("bcpg%3Asuppliers"));
        when(enricher.enrich(List.of(original))).thenReturn(new EnrichedChunk(List.of(enriched), stale));

        new AssociationEnrichingItemWriter(delegate, enricher, cleaner).write(new Chunk<>(List.of(original)));

        InOrder order = inOrder(cleaner, delegate);
        order.verify(cleaner).removeStaleFields(stale, Long.MAX_VALUE);
        ArgumentCaptor<Chunk<ReindexingEvent>> written = chunkCaptor();
        order.verify(delegate).write(written.capture());
        assertThat(written.getValue().getItems()).containsExactly(enriched);
    }

    @Test
    void guardsTheRemovalWithTheRunStartTime() throws Exception {
        ReindexingEvent original = mock(ReindexingEvent.class);
        Map<String, Set<String>> stale = Map.of("doc", Set.of("bcpg%3Asuppliers"));
        when(enricher.enrich(List.of(original))).thenReturn(new EnrichedChunk(List.of(original), stale));
        AssociationEnrichingItemWriter writer = new AssociationEnrichingItemWriter(mockStreamWriter(), enricher, cleaner);
        ExecutionContext context = new ExecutionContext();
        context.putLong(ElasticsearchConstants.REINDEXING_START_TIME, 42L);

        writer.open(context);
        writer.write(new Chunk<>(List.of(original)));

        verify(cleaner).removeStaleFields(stale, 42L);
    }

    @Test
    void forwardsStreamCallbacksToTheDelegate() {
        ItemStreamWriter<ReindexingEvent> delegate = mockStreamWriter();
        AssociationEnrichingItemWriter writer = new AssociationEnrichingItemWriter(delegate, enricher, cleaner);
        ExecutionContext context = new ExecutionContext();

        writer.open(context);
        writer.update(context);
        writer.close();

        verify(delegate).open(context);
        verify(delegate).update(context);
        verify(delegate).close();
    }

    @Test
    void postProcessorWrapsOnlyTheWriterBean() {
        AssociationWriterPostProcessor postProcessor = new AssociationWriterPostProcessor(provider(enricher), provider(cleaner));
        ItemWriter<ReindexingEvent> delegate = mockWriter();

        Object wrapped = postProcessor.postProcessAfterInitialization(delegate, AssociationWriterPostProcessor.WRITER_BEAN_NAME);
        Object other = postProcessor.postProcessAfterInitialization(delegate, "elasticsearchPathWriter");

        assertThat(wrapped).isInstanceOf(AssociationEnrichingItemWriter.class);
        assertThat(((AssociationEnrichingItemWriter) wrapped).getDelegate()).isSameAs(delegate);
        assertThat(other).isSameAs(delegate);
    }

    @Test
    void postProcessorDoesNotWrapTwice() {
        AssociationWriterPostProcessor postProcessor = new AssociationWriterPostProcessor(provider(enricher), provider(cleaner));
        AssociationEnrichingItemWriter writer = new AssociationEnrichingItemWriter(mockWriter(), enricher, cleaner);

        assertThat(postProcessor.postProcessAfterInitialization(writer, AssociationWriterPostProcessor.WRITER_BEAN_NAME))
                .isSameAs(writer);
    }

    @SuppressWarnings("unchecked")
    private static ItemWriter<ReindexingEvent> mockWriter() {
        return mock(ItemWriter.class);
    }

    @SuppressWarnings("unchecked")
    private static ItemStreamWriter<ReindexingEvent> mockStreamWriter() {
        return mock(ItemStreamWriter.class);
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T bean) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(bean);
        return provider;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ArgumentCaptor<Chunk<ReindexingEvent>> chunkCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(Chunk.class);
    }
}
