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

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Collects, while a chunk is written, what the upstream writers report node by node but never raise as a chunk failure: the bulk items the search engine refused (reported to the dead-letter listeners) and the content texts actually indexed.
 * <p>
 * {@link WrittenNodeRecorder} consumes these outcomes once the chunk is written, so that a node is remembered as written only when every write it needed succeeded. Writers of steps that are not recorded (ACL step, dead letter replay) report too; their leftovers are bounded by clearing a set that grows beyond its capacity, which can only make a node be written once more. Thread-safe: the content writer reports from its own thread pool.
 */
public class WriteOutcomeTracker {

    private static final Logger LOGGER = LoggerFactory.getLogger(WriteOutcomeTracker.class);
    private static final char PATH_SEPARATOR = '/';

    private final int capacity;
    private final Set<Long> failedNodeIds = ConcurrentHashMap.newKeySet();
    private final Set<String> failedDocumentIds = ConcurrentHashMap.newKeySet();
    private final Set<String> indexedContentIds = ConcurrentHashMap.newKeySet();

    /**
     * @param capacity the size above which a set of pending outcomes is cleared
     */
    public WriteOutcomeTracker(int capacity) {
        this.capacity = capacity;
    }

    /**
     * Records a bulk item the search engine refused.
     *
     * @param dbId the node database id, when the writer could correlate it
     * @param nodeRef the node reference or document id of the refused item
     */
    public void recordFailure(Long dbId, String nodeRef) {
        if (dbId != null) {
            addBounded(failedNodeIds, dbId);
        }
        if (nodeRef != null) {
            addBounded(failedDocumentIds, documentId(nodeRef));
        }
    }

    /**
     * Records that the extracted text of a node has been indexed.
     *
     * @param documentId the index document id (node uuid)
     */
    public void recordContentIndexed(String documentId) {
        addBounded(indexedContentIds, documentId(documentId));
    }

    /**
     * Consumes the outcomes of one written node.
     *
     * @param written the node
     * @return {@code true} when no write of the node failed and its content, if expected, was indexed
     */
    public boolean consume(WrittenNode written) {
        String documentId = documentId(written.nodeRef());
        boolean nodeFailed = written.dbId() != null && failedNodeIds.remove(written.dbId());
        boolean documentFailed = failedDocumentIds.remove(documentId);
        boolean contentIndexed = indexedContentIds.remove(documentId);
        return !nodeFailed && !documentFailed && (!written.contentExpected() || contentIndexed);
    }

    /**
     * Forgets the outcomes of a node that will not be recorded.
     *
     * @param written the node
     */
    public void discard(WrittenNode written) {
        consume(written);
    }

    /**
     * Returns the document id (node uuid) of a node reference.
     *
     * @param nodeRef a node reference or a bare uuid
     * @return the part after the last slash
     */
    static String documentId(String nodeRef) {
        if (nodeRef == null) {
            return "";
        }
        return nodeRef.substring(nodeRef.lastIndexOf(PATH_SEPARATOR) + 1);
    }

    private <T> void addBounded(Set<T> pending, T value) {
        if (pending.size() >= capacity) {
            LOGGER.debug("Clearing {} pending write outcomes no step consumed", pending.size());
            pending.clear();
        }
        pending.add(value);
    }

    /**
     * A node a chunk wrote.
     *
     * @param dbId the node database id
     * @param nodeRef the node reference
     * @param contentExpected whether the content writer had to index its text
     */
    public record WrittenNode(Long dbId, String nodeRef, boolean contentExpected) {
    }
}
