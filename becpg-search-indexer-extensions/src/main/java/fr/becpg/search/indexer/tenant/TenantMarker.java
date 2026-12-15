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
package fr.becpg.search.indexer.tenant;

import java.io.Serializable;
import java.util.Map;

import org.alfresco.indexing.shared.utils.RepoEventCloneUtils;
import org.alfresco.reindexing.model.ReindexingEvent;

/**
 * Carries the tenant of a node from the step writer, which sees the node database id, to the field extraction, which only sees the event: a transient node property, removed again by {@link TenantFieldPostProcessor} before the document is built.
 */
final class TenantMarker {

    /** Name of the transient property; never indexed. */
    static final String PROPERTY = "becpgIndexerTenant";

    private TenantMarker() {
    }

    /**
     * @param event an event about to be written
     * @param tenant its tenant domain
     * @return a copy of the event carrying the tenant, or the event itself when it has no properties (tombstone)
     */
    static ReindexingEvent mark(ReindexingEvent event, String tenant) {
        Map<String, Serializable> marker = Map.of(PROPERTY, tenant);
        return event.withRepoEvent(RepoEventCloneUtils.withAdditionalProps(event.getRepoEvent(), marker));
    }
}
