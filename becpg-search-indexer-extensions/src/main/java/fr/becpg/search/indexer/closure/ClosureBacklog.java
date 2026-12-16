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
import java.util.Collection;
import java.util.List;

/**
 * Durable queue of the entities whose closure a cascade could not update within the {@link CascadeBudget} of its cycle.
 * <p>
 * An entry names the target index, so several indexed instances can share one store, and the {@link ClosureScope} to
 * recompute. An entity queued twice for the same index and scope is stored once. The entries are recomputed from the
 * database by {@link ClosureBacklogDrainer}, then removed.
 */
public interface ClosureBacklog {

    /**
     * Queues entities, replacing the entries already queued for the same index, scope and entity.
     *
     * @param index the index or alias name the closures are written to
     * @param scope the closure fields to recompute
     * @param nodes the entities
     * @throws IOException if the store cannot be reached
     */
    void add(String index, ClosureScope scope, Collection<EntityNode> nodes) throws IOException;

    /**
     * Reads the oldest entries of an index without removing them.
     *
     * @param index the index or alias name
     * @param limit the maximum number of entries
     * @return the entries, oldest first
     * @throws IOException if the store cannot be reached
     */
    List<Entry> next(String index, int limit) throws IOException;

    /**
     * Removes processed entries; an entry queued again since it was read is kept, so the newer change is not lost.
     *
     * @param entries the entries read by {@link #next(String, int)}
     * @throws IOException if the store cannot be reached
     */
    void remove(Collection<Entry> entries) throws IOException;

    /**
     * @param index the index or alias name
     * @return the number of queued entities for that index
     * @throws IOException if the store cannot be reached
     */
    long size(String index) throws IOException;

    /**
     * A queued entity.
     *
     * @param index the index or alias name the closures are written to
     * @param scope the closure fields to recompute
     * @param node the entity
     * @param queuedAt when it was queued, in epoch milliseconds
     * @param version the store version read with the entry, so a newer one is never removed
     */
    record Entry(String index, ClosureScope scope, EntityNode node, long queuedAt, Version version) {
    }

    /**
     * Optimistic concurrency token of an entry.
     *
     * @param seqNo the sequence number
     * @param primaryTerm the primary term
     */
    record Version(long seqNo, long primaryTerm) {

        /** No version known: the removal is unconditional. */
        public static final Version NONE = new Version(-1L, -1L);

        /**
         * @return whether a version was read
         */
        public boolean isKnown() {
            return seqNo >= 0 && primaryTerm >= 0;
        }
    }
}
