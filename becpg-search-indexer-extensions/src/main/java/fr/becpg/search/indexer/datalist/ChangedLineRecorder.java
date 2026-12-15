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

import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.alfresco.database.connector.PrefixUriMapper;
import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.database.connector.model.QName;

import fr.becpg.search.indexer.filter.DuplicateWriteFilter;

/**
 * Remembers the data list lines read by the steps, and the nodes deleted or archived, until a writer re-enriches their entities.
 * <p>
 * A deleted node ({@code sys:deleted}, any store) or an archived node (archive store) is remembered by uuid whatever its type: once removed, a line no longer leads to its entity in the database, and a purged node has no type left to tell a line from another node. The lines never reach the writers: their types are excluded from the index by the beCPG node filters. They are recorded in front of the processor chain, possibly on several threads, and drained by the next chunk write, which runs on the step thread after all the items of its chunk were processed. Thread-safe.
 */
public class ChangedLineRecorder {

    private static final String PREFIX_SEPARATOR = ":";
    private static final char PATH_SEPARATOR = '/';

    private final Set<String> lineTypes;
    private final Supplier<PrefixUriMapper> prefixes;
    private final Set<Long> pending = ConcurrentHashMap.newKeySet();
    private final Set<String> removed = ConcurrentHashMap.newKeySet();

    /**
     * @param lineTypes the {@code prefix:localName} of the line types whose changes re-enrich their entity
     * @param prefixes the current namespace prefix mapping of the indexer
     */
    public ChangedLineRecorder(Collection<String> lineTypes, Supplier<PrefixUriMapper> prefixes) {
        this.lineTypes = Set.copyOf(lineTypes);
        this.prefixes = prefixes;
    }

    /**
     * Records a node read by a step when it is a live data list line, or a deleted or archived node.
     *
     * @param node the node about to be processed
     */
    public void record(AlfrescoNode node) {
        if (node == null || node.getId() == null) {
            return;
        }
        if (isRemoved(node)) {
            recordRemoved(node.getNodeRef());
        } else if (isLine(node.getType())) {
            pending.add(node.getId());
        }
    }

    /**
     * Takes the lines recorded so far.
     *
     * @return the database ids of the lines, each returned once
     */
    public Set<Long> drain() {
        return drainAll(pending);
    }

    /**
     * Takes the deleted and archived nodes recorded so far.
     *
     * @return their uuids, each returned once
     */
    public Set<String> drainRemoved() {
        return drainAll(removed);
    }

    /**
     * Gives back removed nodes a failed write could not handle, so the next write handles them.
     *
     * @param uuids the uuids of the nodes
     */
    public void restoreRemoved(Collection<String> uuids) {
        removed.addAll(uuids);
    }

    /**
     * @param node a node read by a step
     * @return whether the node was purged or moved to the trashcan
     */
    static boolean isRemoved(AlfrescoNode node) {
        return node.hasBeenMarkedAsDeleted() || DuplicateWriteFilter.ARCHIVE_PROTOCOL.equals(node.getProtocol());
    }

    /**
     * Gives back lines a failed write could not handle, so the next write handles them.
     *
     * @param lineIds the database ids of the lines
     */
    public void restore(Collection<Long> lineIds) {
        pending.addAll(lineIds);
    }

    private void recordRemoved(String nodeRef) {
        int separator = nodeRef == null ? -1 : nodeRef.lastIndexOf(PATH_SEPARATOR);
        if (separator >= 0 && separator < nodeRef.length() - 1) {
            removed.add(nodeRef.substring(separator + 1));
        }
    }

    private static <T> Set<T> drainAll(Set<T> recorded) {
        Set<T> drained = new HashSet<>();
        Iterator<T> iterator = recorded.iterator();
        while (iterator.hasNext()) {
            T value = iterator.next();
            if (recorded.remove(value)) {
                drained.add(value);
            }
        }
        return drained;
    }

    private boolean isLine(QName type) {
        if (type == null || lineTypes.isEmpty()) {
            return false;
        }
        String prefix = prefixes.get().getUriMapping(type.getUri());
        return prefix != null && lineTypes.contains(prefix + PREFIX_SEPARATOR + type.getLocalName());
    }
}
