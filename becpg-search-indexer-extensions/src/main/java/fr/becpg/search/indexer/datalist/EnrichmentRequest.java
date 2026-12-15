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

import java.util.Set;

/**
 * What a chunk changed that may change the beCPG fields of entity documents.
 *
 * @param nodeIds the live nodes written by the chunk and the data list lines changed since the last chunk
 * @param archivedIds the nodes the chunk moved to the trashcan (archive store), whose entity documents lose their beCPG fields
 * @param removedUuids the uuids of the nodes deleted or archived since the last chunk, whatever their type: a removed line leads back to its entity document, a removed entity to the documents whose closures hold it
 */
public record EnrichmentRequest(Set<Long> nodeIds, Set<Long> archivedIds, Set<String> removedUuids) {

    /**
     * @param nodeIds the live nodes written by the chunk and the data list lines changed since the last chunk
     * @param archivedIds the nodes the chunk moved to the trashcan
     * @param removedUuids the uuids of the nodes deleted or archived since the last chunk
     */
    public EnrichmentRequest {
        nodeIds = Set.copyOf(nodeIds);
        archivedIds = Set.copyOf(archivedIds);
        removedUuids = Set.copyOf(removedUuids);
    }

    /**
     * @param nodeIds the live nodes written by the chunk and the data list lines changed
     * @return a request without removal
     */
    public static EnrichmentRequest ofNodes(Set<Long> nodeIds) {
        return new EnrichmentRequest(nodeIds, Set.of(), Set.of());
    }

    /**
     * @return whether the chunk changed nothing the enrichment handles
     */
    public boolean isEmpty() {
        return nodeIds.isEmpty() && archivedIds.isEmpty() && removedUuids.isEmpty();
    }
}
