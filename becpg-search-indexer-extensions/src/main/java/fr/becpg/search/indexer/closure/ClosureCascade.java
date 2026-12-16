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
 * <p>
 * Every lookup runs even when the budget is exhausted, capped at {@code becpg.closure.backlog-lookup-limit} entities
 * (plus the entities of the chunk): the candidates the budget grants are written at once, the others are queued in the
 * {@link ClosureBacklog} and recomputed later by {@link ClosureBacklogDrainer}. Only the entities beyond the lookup cap
 * are lost (logged at WARN); they keep a stale closure until they are written again.
 */
public class ClosureCascade {

    private static final Logger LOGGER = LoggerFactory.getLogger(ClosureCascade.class);

    private static final String WHERE_USED = "where-used";
    private static final String REFERENCES = "collections and specifications";
    private static final String REMOVALS = "deleted or archived entities";
    private static final String LOOKUP_LIMIT_PROPERTY = ClosureIndexingProperties.PREFIX + ".backlog-lookup-limit";

    private final CascadeParts parts;
    private final CascadeBudget budget;
    private final int backlogLookupLimit;

    /**
     * The collaborators of the cascade.
     *
     * @param reader the closure reader
     * @param gateway the search engine calls, to find the documents still referencing a written entity
     * @param writer the bulk writer of partial updates
     * @param backlog the durable queue of the entities beyond the budget
     */
    public record CascadeParts(ClosureReader reader, EntityDocumentGateway gateway, EntityDocumentWriter writer,
            ClosureBacklog backlog) {
    }

    /**
     * @param parts the collaborators
     * @param budget the cascade budget of the cycle
     * @param backlogLookupLimit the maximum number of entities one lookup returns, whatever the budget left
     */
    public ClosureCascade(CascadeParts parts, CascadeBudget budget, int backlogLookupLimit) {
        this.parts = parts;
        this.budget = budget;
        this.backlogLookupLimit = backlogLookupLimit;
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

    private record Target(String index, ClosureScope scope, ClosureQNameIds ids, String reason) {
    }

    /**
     * Recomputes the closures of the entities still indexed as using or referencing removed nodes.
     * <p>
     * A deleted or archived node has lost its associations in the database, so the entities above it are found in the index: their closure fields hold its node reference. Their closures are read again from the database, without it, at once within the budget, through the backlog beyond it.
     *
     * @param request what the chunk removed
     * @throws UncheckedIOException if the search engine cannot be reached
     */
    public void propagateRemoval(RemovalRequest request) {
        if (request.removedUuids().isEmpty()) {
            return;
        }
        Set<Long> writtenIds = new HashSet<>(EntityDocumentWriter.idsOf(request.written()));
        List<EntityNode> referencing = excluding(referencingRemoved(request), writtenIds);
        int written = apply(new Target(request.index(), ClosureScope.ALL, request.ids(), REMOVALS), referencing);
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Closure cascade of {} removed nodes: {} entities, {} written", request.removedUuids().size(),
                    referencing.size(), written);
        }
    }

    /**
     * Updates the closures of the entities depending on the written ones, at once within the budget, through the backlog beyond it.
     *
     * @param request what the chunk wrote and what changed
     * @throws UncheckedIOException if the search engine cannot be reached
     */
    public void propagate(CascadeRequest request) {
        Set<Long> writtenIds = new HashSet<>(EntityDocumentWriter.idsOf(request.written()));
        List<EntityNode> ancestors = excluding(ancestorsOf(request), writtenIds);
        int ancestorsWritten = apply(new Target(request.index(), ClosureScope.WHERE_USED, request.ids(), WHERE_USED), ancestors);
        List<EntityNode> dependents = excluding(dependentsOf(request), writtenIds);
        int dependentsWritten = apply(new Target(request.index(), ClosureScope.REFERENCES, request.ids(), REFERENCES),
                dependents);
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Closure cascade of {} entities: {} ancestors ({} written), {} dependents ({} written)",
                    writtenIds.size(), ancestors.size(), ancestorsWritten, dependents.size(), dependentsWritten);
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

    /**
     * Writes the candidates the budget grants and queues the others; the queue is written first, so a failure never
     * loses a refused candidate.
     *
     * @param target the index, scope and qname ids of the propagation
     * @param candidates the entities to update, in order
     * @return the number of candidates written at once
     */
    private int apply(Target target, List<EntityNode> candidates) {
        List<EntityNode> granted = budget.take(candidates, target.reason());
        queue(target, candidates.subList(granted.size(), candidates.size()));
        write(target, granted);
        return granted.size();
    }

    private void queue(Target target, List<EntityNode> refused) {
        if (refused.isEmpty()) {
            return;
        }
        try {
            parts.backlog().add(target.index(), target.scope(), refused);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot queue " + refused.size() + " entities in the closure backlog", e);
        }
    }

    private List<EntityNode> ancestorsOf(CascadeRequest request) {
        if (request.whereUsedChanged().isEmpty()) {
            return List.of();
        }
        int limit = lookupLimit(request.written().size());
        List<EntityNode> ancestors = parts.reader().ancestors(request.whereUsedChanged(), request.ids(), limit);
        warnIfCapped(ancestors.size(), limit, WHERE_USED);
        return ancestors;
    }

    private List<EntityNode> dependentsOf(CascadeRequest request) {
        int limit = lookupLimit(request.written().size());
        Map<Long, EntityNode> dependents = new LinkedHashMap<>();
        List<EntityNode> listed = parts.reader().dependents(EntityDocumentWriter.idsOf(request.written()), request.ids(), limit);
        warnIfCapped(listed.size(), limit, REFERENCES);
        for (EntityNode node : listed) {
            dependents.putIfAbsent(node.id(), node);
        }
        for (EntityNode node : parts.reader().nodesByUuid(stillReferencing(request, limit))) {
            dependents.putIfAbsent(node.id(), node);
        }
        return new ArrayList<>(dependents.values());
    }

    private List<String> stillReferencing(CascadeRequest request, int limit) {
        List<String> nodeRefs = new ArrayList<>();
        for (EntityNode node : request.written()) {
            nodeRefs.add(parts.reader().nodeRef(node.uuid()));
        }
        try {
            List<String> found = parts.gateway().findReferencing(request.index(), ClosureFields.referenceFields(), nodeRefs, limit);
            warnIfCapped(found.size(), limit, REFERENCES);
            return found;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot find the documents referencing the written entities", e);
        }
    }

    private List<EntityNode> referencingRemoved(RemovalRequest request) {
        List<String> nodeRefs = new ArrayList<>();
        for (String uuid : request.removedUuids()) {
            nodeRefs.add(parts.reader().nodeRef(uuid));
        }
        int limit = lookupLimit(request.written().size());
        List<String> found;
        try {
            found = parts.gateway().findReferencing(request.index(), ClosureFields.allFields(), nodeRefs, limit);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot find the documents referencing the removed nodes", e);
        }
        warnIfCapped(found.size(), limit, REMOVALS);
        List<String> live = new ArrayList<>(found);
        live.removeAll(request.removedUuids());
        return parts.reader().nodesByUuid(live);
    }

    /**
     * @param writtenCount the entities of the chunk, which a lookup may return and which are then skipped
     * @return the maximum number of entities one lookup returns
     */
    private int lookupLimit(int writtenCount) {
        return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(backlogLookupLimit, budget.remaining()) + writtenCount);
    }

    private static void warnIfCapped(int found, int limit, String reason) {
        if (found >= limit) {
            LOGGER.warn("Closure cascade lookup capped at {} entities ({}): the entities beyond are neither updated nor queued"
                    + " and keep a stale closure until written again; raise {}", limit, reason, LOOKUP_LIMIT_PROPERTY);
        }
    }

    private void write(Target target, List<EntityNode> nodes) {
        if (nodes.isEmpty()) {
            return;
        }
        Map<Long, Map<String, List<String>>> values = parts.reader().read(EntityDocumentWriter.idsOf(nodes), target.scope(),
                target.ids());
        parts.writer().write(target.index(), EntityDocumentWriter.documentsOf(nodes, values));
    }
}
