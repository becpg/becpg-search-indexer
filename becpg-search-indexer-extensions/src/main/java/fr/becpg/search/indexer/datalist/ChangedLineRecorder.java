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

/**
 * Remembers the data list lines read by the steps until a writer re-enriches their entities.
 * <p>
 * The lines never reach the writers: their types are excluded from the index by the beCPG node filters. They are recorded in front of the processor chain, possibly on several threads, and drained by the next chunk write, which runs on the step thread after all the items of its chunk were processed. Thread-safe.
 */
public class ChangedLineRecorder {

    private static final String PREFIX_SEPARATOR = ":";

    private final Set<String> lineTypes;
    private final Supplier<PrefixUriMapper> prefixes;
    private final Set<Long> pending = ConcurrentHashMap.newKeySet();

    /**
     * @param lineTypes the {@code prefix:localName} of the line types whose changes re-enrich their entity
     * @param prefixes the current namespace prefix mapping of the indexer
     */
    public ChangedLineRecorder(Collection<String> lineTypes, Supplier<PrefixUriMapper> prefixes) {
        this.lineTypes = Set.copyOf(lineTypes);
        this.prefixes = prefixes;
    }

    /**
     * Records a node read by a step when it is a data list line.
     *
     * @param node the node about to be processed
     */
    public void record(AlfrescoNode node) {
        if (node != null && node.getId() != null && isLine(node.getType())) {
            pending.add(node.getId());
        }
    }

    /**
     * Takes the lines recorded so far.
     *
     * @return the database ids of the lines, each returned once
     */
    public Set<Long> drain() {
        Set<Long> drained = new HashSet<>();
        Iterator<Long> iterator = pending.iterator();
        while (iterator.hasNext()) {
            Long id = iterator.next();
            if (pending.remove(id)) {
                drained.add(id);
            }
        }
        return drained;
    }

    /**
     * Gives back lines a failed write could not handle, so the next write handles them.
     *
     * @param lineIds the database ids of the lines
     */
    public void restore(Collection<Long> lineIds) {
        pending.addAll(lineIds);
    }

    private boolean isLine(QName type) {
        if (type == null || lineTypes.isEmpty()) {
            return false;
        }
        String prefix = prefixes.get().getUriMapping(type.getUri());
        return prefix != null && lineTypes.contains(prefix + PREFIX_SEPARATOR + type.getLocalName());
    }
}
