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

import static org.alfresco.elasticsearch.shared.ElasticsearchConstants.TYPE_DELETED;

import java.util.LinkedHashSet;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.item.ItemStream;
import org.springframework.batch.infrastructure.item.ItemStreamException;
import org.springframework.batch.infrastructure.item.ItemStreamWriter;
import org.springframework.batch.infrastructure.item.ItemWriter;

import org.alfresco.reindexing.model.ReindexingEvent;
import org.alfresco.repo.event.v1.model.EventData;
import org.alfresco.repo.event.v1.model.EventType;
import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.RepoEvent;

/**
 * Decorates the upstream {@code writer} bean: lets the upstream writers index the chunk, then queues the entity documents
 * it created or updated for the embedding worker.
 * <p>
 * Queuing never fails the chunk and never calls becpg-ai: the lexical document is written whatever happens to its vector.
 */
public class EmbeddingQueueingItemWriter implements ItemStreamWriter<ReindexingEvent> {

    private static final Logger LOGGER = LoggerFactory.getLogger(EmbeddingQueueingItemWriter.class);

    private static final Set<String> QUEUED_EVENT_TYPES = Set.of(EventType.NODE_CREATED.getType(), EventType.NODE_UPDATED.getType());

    private final ItemWriter<ReindexingEvent> delegate;
    private final EmbeddingQueue queue;
    private final Set<String> entityTypes;

    /**
     * @param delegate the upstream writer, possibly already decorated
     * @param queue the embedding queue
     * @param entityTypes the types whose documents get a vector, as {@code prefix:localName}
     */
    public EmbeddingQueueingItemWriter(ItemWriter<ReindexingEvent> delegate, EmbeddingQueue queue, Set<String> entityTypes) {
        this.delegate = delegate;
        this.queue = queue;
        this.entityTypes = Set.copyOf(entityTypes);
    }

    @Override
    public void write(Chunk<? extends ReindexingEvent> chunk) throws Exception {
        delegate.write(chunk);
        Set<String> documentIds = entityDocumentIds(chunk);
        if (documentIds.isEmpty()) {
            return;
        }
        try {
            int left = queue.offer(documentIds);
            if (left > 0 && !queue.isDisabled()) {
                LOGGER.warn("Embedding queue full: {} entities left without a new vector until their next change", left);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            LOGGER.error("Cannot queue {} entities for their vector", documentIds.size(), e);
        }
    }

    @Override
    public void open(ExecutionContext executionContext) throws ItemStreamException {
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
     * @return the upstream writer
     */
    public ItemWriter<ReindexingEvent> getDelegate() {
        return delegate;
    }

    /**
     * @param chunk the chunk written
     * @return the ids of the live entity documents it created or updated
     */
    Set<String> entityDocumentIds(Chunk<? extends ReindexingEvent> chunk) {
        Set<String> documentIds = new LinkedHashSet<>();
        for (ReindexingEvent event : chunk.getItems()) {
            RepoEvent<EventData<NodeResource>> repoEvent = event.getRepoEvent();
            NodeResource resource = repoEvent == null || repoEvent.getData() == null ? null : repoEvent.getData().getResource();
            if (resource != null && isLiveEntity(repoEvent.getType(), resource)) {
                documentIds.add(resource.getId());
            }
        }
        return documentIds;
    }

    private boolean isLiveEntity(String eventType, NodeResource resource) {
        return QUEUED_EVENT_TYPES.contains(eventType) && resource.getId() != null && !TYPE_DELETED.equals(resource.getNodeType())
                && entityTypes.contains(resource.getNodeType());
    }
}
