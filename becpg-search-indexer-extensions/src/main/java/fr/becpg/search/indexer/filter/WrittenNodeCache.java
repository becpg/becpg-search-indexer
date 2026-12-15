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
package fr.becpg.search.indexer.filter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Remembers, for the most recently written nodes, the commit time of the repository transaction whose state was written to the index.
 * <p>
 * A node read again with the same commit time carries exactly the state already indexed: the reader loads the current row of {@code alf_node}, and its {@code transaction_id} only changes when the node changes. The cache is a bounded LRU map, so its memory stays flat whatever the repository size; an evicted node is simply written again. Thread-safe: every method is synchronized, and each one is a single map operation.
 */
public class WrittenNodeCache {

    private static final float LOAD_FACTOR = 0.75f;
    private static final int INITIAL_CAPACITY = 1024;

    private final Map<Long, Long> commitTimeByNode;

    /**
     * Creates an empty cache.
     *
     * @param maxEntries the number of nodes remembered, at least 1
     */
    public WrittenNodeCache(int maxEntries) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be at least 1, was " + maxEntries);
        }
        this.commitTimeByNode = new LinkedHashMap<>(Math.min(maxEntries, INITIAL_CAPACITY), LOAD_FACTOR, true) {

            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, Long> eldest) {
                return size() > maxEntries;
            }
        };
    }

    /**
     * Tells whether the state of a node at a commit time, or a newer one, has already been written.
     *
     * @param dbId the node database id
     * @param commitTimeMs the commit time of the node transaction, in epoch milliseconds
     * @return {@code true} when that state is already in the index
     */
    public synchronized boolean isWritten(long dbId, long commitTimeMs) {
        Long written = commitTimeByNode.get(dbId);
        return written != null && written >= commitTimeMs;
    }

    /**
     * Records that the state of a node at a commit time has been written; an older commit time never replaces a newer one.
     *
     * @param dbId the node database id
     * @param commitTimeMs the commit time of the node transaction, in epoch milliseconds
     */
    public synchronized void recordWritten(long dbId, long commitTimeMs) {
        commitTimeByNode.merge(dbId, commitTimeMs, Math::max);
    }

    /**
     * Forgets every node, so that the next windows write them all again.
     */
    public synchronized void clear() {
        commitTimeByNode.clear();
    }

    /**
     * Returns the number of remembered nodes.
     *
     * @return the count
     */
    public synchronized int size() {
        return commitTimeByNode.size();
    }
}
