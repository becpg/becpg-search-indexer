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
package fr.becpg.search.indexer.acl;

import java.util.concurrent.atomic.AtomicLong;

import org.alfresco.reindexing.writers.BulkItemFailureListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Counts the documents the ACL tracker failed to write, for the status API and for the tracker itself.
 * <p>
 * The counting listener is always given to the writer, which turns off the upstream
 * {@code alfresco.reindex.failOnTerminalWriteErrors} guard for the ACL step. That guard is replaced by a
 * stricter one: {@code AclChangeTrackingService} compares the count before and after each run and
 * does not advance the watermark when it grew, whatever the dead-letter and fail-on-error settings, so
 * a refused permission update is retried instead of being left behind.
 * <p>
 * Deliberately not a {@link BulkItemFailureListener} bean: upstream resolves that type with
 * {@code ObjectProvider#getIfAvailable()}, which a second bean would break.
 */
public class AclWriteFailureCounter {

    private static final Logger LOGGER = LoggerFactory.getLogger(AclWriteFailureCounter.class);

    private final AtomicLong failures = new AtomicLong();

    /**
     * Builds the listener given to the tracker's writer: it counts each failure, then hands it to the
     * upstream dead-letter listener when there is one.
     *
     * @param deadLetterListener upstream listener, or {@code null} when the dead-letter queue is disabled
     * @return the listener
     */
    public BulkItemFailureListener listenerDelegatingTo(BulkItemFailureListener deadLetterListener) {
        return (dbId, nodeRef, sourceCommitTimeMs, errorType, errorReason) -> {
            failures.incrementAndGet();
            LOGGER.warn("ACL reindex of node {} refused by the search engine: {} {}", dbId, errorType, errorReason);
            if (deadLetterListener != null) {
                deadLetterListener.onBulkItemFailure(dbId, nodeRef, sourceCommitTimeMs, errorType, errorReason);
            }
        };
    }

    /**
     * @return documents that failed to be written since start-up
     */
    public long getFailureCount() {
        return failures.get();
    }
}
