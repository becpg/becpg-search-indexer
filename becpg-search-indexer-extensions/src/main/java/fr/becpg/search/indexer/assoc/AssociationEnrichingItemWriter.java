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

import static org.alfresco.elasticsearch.shared.ElasticsearchConstants.REINDEXING_START_TIME;

import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.item.ItemStream;
import org.springframework.batch.infrastructure.item.ItemStreamException;
import org.springframework.batch.infrastructure.item.ItemStreamWriter;
import org.springframework.batch.infrastructure.item.ItemWriter;

import org.alfresco.reindexing.model.ReindexingEvent;

/**
 * Decorates the upstream {@code writer} bean: adds the association fields of the whole chunk, removes the stale ones, then lets the upstream writers index the chunk.
 * <p>
 * The removal is guarded by the start time of the run, read from the step execution context like the upstream writers do, so a run working on an older snapshot never removes a field a newer run restored.
 * <p>
 * The writer is the only point of the step that sees a whole chunk at once (the processors run item by item, possibly on several threads), so it is where the associations are read with one query per chunk. The stale fields are removed before the write: if the removal fails, the chunk fails and is retried before anything was overwritten, so the stale fields are still found on the retry.
 */
public class AssociationEnrichingItemWriter implements ItemStreamWriter<ReindexingEvent> {

    private final ItemWriter<ReindexingEvent> delegate;
    private final AssociationEnricher enricher;
    private final StaleAssociationCleaner cleaner;
    private volatile ExecutionContext executionContext;

    /**
     * @param delegate the upstream composite writer
     * @param enricher the association enricher
     * @param cleaner the stale field remover
     */
    public AssociationEnrichingItemWriter(ItemWriter<ReindexingEvent> delegate, AssociationEnricher enricher,
            StaleAssociationCleaner cleaner) {
        this.delegate = delegate;
        this.enricher = enricher;
        this.cleaner = cleaner;
    }

    @Override
    public void write(Chunk<? extends ReindexingEvent> chunk) throws Exception {
        EnrichedChunk enriched = enricher.enrich(chunk.getItems());
        cleaner.removeStaleFields(enriched.staleFields(), runStartTime());
        delegate.write(new Chunk<>(enriched.events()));
    }

    @Override
    public void open(ExecutionContext executionContext) throws ItemStreamException {
        this.executionContext = executionContext;
        if (delegate instanceof ItemStream stream) {
            stream.open(executionContext);
        }
    }

    @Override
    public void update(ExecutionContext executionContext) throws ItemStreamException {
        if (delegate instanceof ItemStream stream) {
            stream.update(executionContext);
        }
    }

    @Override
    public void close() throws ItemStreamException {
        if (delegate instanceof ItemStream stream) {
            stream.close();
        }
    }

    /**
     * @return the start time of the current run, or {@link Long#MAX_VALUE} (no guard) when the step did not record it, as upstream
     */
    long runStartTime() {
        ExecutionContext context = executionContext;
        return context == null ? Long.MAX_VALUE : context.getLong(REINDEXING_START_TIME, Long.MAX_VALUE);
    }

    /**
     * @return the upstream writer
     */
    public ItemWriter<ReindexingEvent> getDelegate() {
        return delegate;
    }
}
