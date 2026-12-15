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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Propagates the change of a chunk to the entities whose closures depend on it.
 * <p>
 * Three propagations, all within the {@link CascadeBudget} of the cycle:
 * <ul>
 * <li>where-used: when the composition, packaging or process closure of a written entity changed, every entity above it (at every level) gets its where-used fields recomputed;</li>
 * <li>references: the products listed by a written collection or specification, assigned to a written specification, or still indexed as referencing it, get their collection and specification fields recomputed, so a product removed from a list loses the value too;</li>
 * <li>removals: the entities still indexed with a deleted or archived node in a closure field (every level above it, the products of a collection or specification) get all their closures recomputed.</li>
 * </ul>
 * The entities written by the chunk itself are skipped: their fields were just written.
 */
public class ClosureCascade {

    private static final Logger LOGGER = LoggerFactory.getLogger(ClosureCascade.class);

    private static final String WHERE_USED = "where-used";
    private static final String REFERENCES = "collections and specifications";
    private static final String REMOVALS = "deleted or archived entities";

    private final ClosureReader reader;
    private final EntityDocumentGateway gateway;
    private final EntityDocumentWriter writer;
    private final CascadeBudget budget;

    /**
     * @param reader the closure reader
     * @param gateway the search engine calls, to find the documents still referencing a written entity
     * @param writer the bulk writer of partial updates
     * @param budget the cascade budget of the cycle
     */
    public ClosureCascade(ClosureReader reader, EntityDocumentGateway gateway, EntityDocumentWriter writer, CascadeBudget budget) {
        this.reader = reader;
        this.gateway = gateway;
        this.writer = writer;
        this.budget = budget;
    }

    /**
     * What a chunk wrote and what changed.
     *
     * @param index the index or alias name
     * @param written the entities whose fields the chunk wrote
     * @param whereUsedChanged the database ids of the written entities whose where-used closure changed
     * @param ids the qname ids of the chunk
     */
    public record CascadeRequest(String index, List<EntityNode> written, Set<Long> whereUsedChanged, ClosureQNameIds ids) {
    }

    /**
     * What a chunk removed from the repository.
     *
     * @param index the index or alias name
     * @param removedUuids the uuids of the deleted or archived nodes, which are the ids of their documents
     * @param written the entities whose fields the chunk wrote, skipped
     * @param ids the qname ids of the chunk
     */
    public record RemovalRequest(String index, Set<String> removedUuids, List<EntityNode> written, ClosureQNameIds ids) {
    }

    /**
     * Recomputes the closures of the entities still indexed as using or referencing removed nodes.
     * <p>
     * A deleted or archived node has lost its associations in the database, so the entities above it are found in the index: their closure fields hold its node reference. Their closures are read again from the database, without it.
     *
     * @param request what the chunk removed
     * @throws UncheckedIOException if the search engine cannot be reached
     */
    public void propagateRemoval(RemovalRequest request) {
        if (request.removedUuids().isEmpty()) {
            return;
        }
        if (budget.remaining() == 0) {
            budget.refuseUnknown(REMOVALS);
            return;
        }
        Set<Long> writtenIds = new HashSet<>(EntityDocumentWriter.idsOf(request.written()));
        List<EntityNode> referencing = budget.take(excluding(referencingRemoved(request), writtenIds), REMOVALS);
        write(request.index(), referencing, ClosureScope.ALL, request.ids());
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Closure cascade of {} removed nodes: {} entities", request.removedUuids().size(), referencing.size());
        }
    }

    /**
     * Updates the closures of the entities depending on the written ones.
     *
     * @param request what the chunk wrote and what changed
     * @throws UncheckedIOException if the search engine cannot be reached
     */
    public void propagate(CascadeRequest request) {
        Set<Long> writtenIds = new HashSet<>(EntityDocumentWriter.idsOf(request.written()));
        List<EntityNode> ancestors = budget.take(excluding(ancestorsOf(request), writtenIds), WHERE_USED);
        write(request, ancestors, ClosureScope.WHERE_USED);
        List<EntityNode> dependents = budget.take(excluding(dependentsOf(request), writtenIds), REFERENCES);
        write(request, dependents, ClosureScope.REFERENCES);
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Closure cascade of {} entities: {} ancestors, {} dependents", writtenIds.size(), ancestors.size(),
                    dependents.size());
        }
    }

    /**
     * @param candidates entities found by cascade
     * @param writtenIds the entities written by the chunk
     * @return the candidates not written by the chunk, in order
     */
    static List<EntityNode> excluding(List<EntityNode> candidates, Set<Long> writtenIds) {
        List<EntityNode> kept = new ArrayList<>();
        for (EntityNode candidate : candidates) {
            if (!writtenIds.contains(candidate.id())) {
                kept.add(candidate);
            }
        }
        return kept;
    }

    private List<EntityNode> ancestorsOf(CascadeRequest request) {
        if (request.whereUsedChanged().isEmpty()) {
            return List.of();
        }
        if (budget.remaining() == 0) {
            budget.refuseUnknown(WHERE_USED);
            return List.of();
        }
        return reader.ancestors(request.whereUsedChanged(), request.ids(), lookupLimit(request));
    }

    private List<EntityNode> dependentsOf(CascadeRequest request) {
        if (budget.remaining() == 0) {
            return List.of();
        }
        int limit = lookupLimit(request);
        Map<Long, EntityNode> dependents = new LinkedHashMap<>();
        for (EntityNode node : reader.dependents(EntityDocumentWriter.idsOf(request.written()), request.ids(), limit)) {
            dependents.putIfAbsent(node.id(), node);
        }
        for (EntityNode node : reader.nodesByUuid(stillReferencing(request, limit))) {
            dependents.putIfAbsent(node.id(), node);
        }
        return new ArrayList<>(dependents.values());
    }

    private List<String> stillReferencing(CascadeRequest request, int limit) {
        List<String> nodeRefs = new ArrayList<>();
        for (EntityNode node : request.written()) {
            nodeRefs.add(reader.nodeRef(node.uuid()));
        }
        try {
            return gateway.findReferencing(request.index(), ClosureFields.referenceFields(), nodeRefs, limit);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot find the documents referencing the written entities", e);
        }
    }

    private List<EntityNode> referencingRemoved(RemovalRequest request) {
        List<String> nodeRefs = new ArrayList<>();
        for (String uuid : request.removedUuids()) {
            nodeRefs.add(reader.nodeRef(uuid));
        }
        List<String> found;
        try {
            found = gateway.findReferencing(request.index(), ClosureFields.allFields(), nodeRefs,
                    lookupLimit(request.written().size()));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot find the documents referencing the removed nodes", e);
        }
        List<String> live = new ArrayList<>(found);
        live.removeAll(request.removedUuids());
        return reader.nodesByUuid(live);
    }

    private int lookupLimit(CascadeRequest request) {
        return lookupLimit(request.written().size());
    }

    private int lookupLimit(int writtenCount) {
        return (int) Math.min(Integer.MAX_VALUE, (long) budget.remaining() + writtenCount + 1);
    }

    private void write(CascadeRequest request, List<EntityNode> nodes, ClosureScope scope) {
        write(request.index(), nodes, scope, request.ids());
    }

    private void write(String index, List<EntityNode> nodes, ClosureScope scope, ClosureQNameIds ids) {
        if (nodes.isEmpty()) {
            return;
        }
        Map<Long, Map<String, List<String>>> values = reader.read(EntityDocumentWriter.idsOf(nodes), scope, ids);
        writer.write(index, EntityDocumentWriter.documentsOf(nodes, values));
    }
}
