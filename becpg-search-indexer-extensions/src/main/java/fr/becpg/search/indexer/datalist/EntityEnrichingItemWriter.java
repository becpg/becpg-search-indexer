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

import static org.alfresco.elasticsearch.shared.ElasticsearchConstants.TYPE_DELETED;

import java.io.UncheckedIOException;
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
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;

import org.alfresco.indexing.shared.utils.DeletionTypeChecker;
import org.alfresco.reindexing.model.ReindexingEvent;
import org.alfresco.repo.event.v1.model.EventData;
import org.alfresco.repo.event.v1.model.EventType;
import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.RepoEvent;

import fr.becpg.search.indexer.closure.CascadeBudget;

/**
 * Decorates the upstream {@code writer} bean: lets the upstream writers index the chunk, then writes the nested data lists and the closures of the entities the chunk touched, and clears those of the entities it moved to the trashcan.
 * <p>
 * The beCPG fields are written after the upstream writes, as partial updates, so a new entity document exists when they arrive and the upstream scripted updates (which only assign their own fields) keep them. A transient failure (search engine or database unreachable) fails the chunk, which is retried; any other failure is logged and the chunk goes on, so a data list problem never blocks the indexing of the documents. Opening the writer starts a new cascade cycle.
 */
public class EntityEnrichingItemWriter implements ItemStreamWriter<ReindexingEvent> {

    private static final Logger LOGGER = LoggerFactory.getLogger(EntityEnrichingItemWriter.class);

    private static final Set<String> ENRICHED_EVENT_TYPES = Set.of(EventType.NODE_CREATED.getType(),
            EventType.NODE_UPDATED.getType());

    private final ItemWriter<ReindexingEvent> delegate;
    private final EntityEnrichment enrichment;
    private final ChangedLineRecorder recorder;
    private final CascadeBudget budget;

    /**
     * @param delegate the upstream writer, possibly already decorated
     * @param enrichment the entity enrichment
     * @param recorder the changed line recorder
     * @param budget the cascade budget, reset when a step opens the writer
     */
    public EntityEnrichingItemWriter(ItemWriter<ReindexingEvent> delegate, EntityEnrichment enrichment,
            ChangedLineRecorder recorder, CascadeBudget budget) {
        this.delegate = delegate;
        this.enrichment = enrichment;
        this.recorder = recorder;
        this.budget = budget;
    }

    @Override
    public void write(Chunk<? extends ReindexingEvent> chunk) throws Exception {
        delegate.write(chunk);
        Set<Long> lineIds = recorder.drain();
        Set<String> removedUuids = recorder.drainRemoved();
        Set<Long> nodeIds = liveNodeIds(chunk);
        nodeIds.addAll(lineIds);
        EnrichmentRequest request = new EnrichmentRequest(nodeIds, archivedNodeIds(chunk), removedUuids);
        try {
            enrichment.enrich(request);
        } catch (UncheckedIOException | TransientDataAccessException | RecoverableDataAccessException e) {
            recorder.restore(lineIds);
            recorder.restoreRemoved(removedUuids);
            throw e;
        } catch (RuntimeException e) {
            LOGGER.error("Cannot write the data lists and closures of {} nodes; they are written again with their next change",
                    nodeIds.size(), e);
        }
    }

    @Override
    public void open(ExecutionContext executionContext) throws ItemStreamException {
        budget.reset();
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
     * @param event an event of the chunk
     * @return whether the event writes a live node, which may be an entity
     */
    static boolean isLiveNode(ReindexingEvent event) {
        RepoEvent<EventData<NodeResource>> repoEvent = event.getRepoEvent();
        if (event.getNodeDbId() == null || repoEvent == null || repoEvent.getData() == null) {
            return false;
        }
        NodeResource resource = repoEvent.getData().getResource();
        return resource != null && !TYPE_DELETED.equals(resource.getNodeType())
                && ENRICHED_EVENT_TYPES.contains(repoEvent.getType());
    }

    /**
     * @param event an event of the chunk
     * @return whether the event moves a node to the trashcan (archive store)
     */
    static boolean isArchivedNode(ReindexingEvent event) {
        return event.getNodeDbId() != null && DeletionTypeChecker.isArchiveDelete(event.getRepoEvent());
    }

    /**
     * @return the upstream writer
     */
    public ItemWriter<ReindexingEvent> getDelegate() {
        return delegate;
    }

    private static Set<Long> archivedNodeIds(Chunk<? extends ReindexingEvent> chunk) {
        Set<Long> nodeIds = new LinkedHashSet<>();
        for (ReindexingEvent event : chunk.getItems()) {
            if (isArchivedNode(event)) {
                nodeIds.add(event.getNodeDbId());
            }
        }
        return nodeIds;
    }

    private static Set<Long> liveNodeIds(Chunk<? extends ReindexingEvent> chunk) {
        Set<Long> nodeIds = new LinkedHashSet<>();
        for (ReindexingEvent event : chunk.getItems()) {
            if (isLiveNode(event)) {
                nodeIds.add(event.getNodeDbId());
            }
        }
        return nodeIds;
    }
}
