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

import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.infrastructure.item.ItemProcessor;

import org.alfresco.database.connector.model.AlfrescoNode;

/**
 * Drops a node whose current state (database id and commit time of its transaction) has already been written by an earlier cycle.
 * <p>
 * The continuous indexing reads again every node committed in the overlap of two consecutive windows; without this filter each of them is converted, its paths resolved, its content transformed and its document rewritten at every cycle. The filter runs before the upstream processors, so a dropped node costs one map lookup. Deleted and archived nodes always go through: a delete must never be lost, and they are not remembered by {@link WrittenNodeRecorder} anyway.
 */
public class DuplicateWriteFilter implements ItemProcessor<AlfrescoNode, AlfrescoNode> {

    /** Store protocol of the archived nodes, which the upstream processor turns into deletes. */
    public static final String ARCHIVE_PROTOCOL = "archive";

    private static final Logger LOGGER = LoggerFactory.getLogger(DuplicateWriteFilter.class);

    private final WrittenNodeCache cache;
    private final DeduplicationScope scope;
    private final AtomicLong droppedCount = new AtomicLong();

    /**
     * @param cache the nodes already written
     * @param scope tells whether the current step is deduplicated
     */
    public DuplicateWriteFilter(WrittenNodeCache cache, DeduplicationScope scope) {
        this.cache = cache;
        this.scope = scope;
    }

    @Override
    public AlfrescoNode process(AlfrescoNode node) {
        if (!isCandidate(node) || !scope.isDeduplicating()) {
            return node;
        }
        if (!cache.isWritten(node.getId(), node.getTimestamp())) {
            return node;
        }
        long dropped = droppedCount.incrementAndGet();
        if (LOGGER.isTraceEnabled()) {
            LOGGER.trace("Node {} already written at commit time {} ({} dropped so far)", node.getId(),
                    node.getTimestamp(), dropped);
        }
        return null;
    }

    /**
     * Returns the number of nodes dropped since the start.
     *
     * @return the count
     */
    public long droppedCount() {
        return droppedCount.get();
    }

    private static boolean isCandidate(AlfrescoNode node) {
        return node.getId() != null && node.getTimestamp() > 0 && !node.hasBeenMarkedAsDeleted()
                && !ARCHIVE_PROTOCOL.equals(node.getProtocol());
    }
}
