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
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;

import org.alfresco.reindexing.model.ReindexingEvent;
import org.alfresco.repo.event.v1.model.EventData;
import org.alfresco.repo.event.v1.model.EventType;
import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.RepoEvent;

/**
 * Builds reindexing events for the tenant tests.
 */
final class TenantTestEvents {

    private TenantTestEvents() {
    }

    static ReindexingEvent event(Long nodeDbId) {
        Map<String, Serializable> properties = new HashMap<>();
        properties.put("cm:title", "title");
        NodeResource resource = NodeResource.builder().setId("node-" + nodeDbId).setNodeType("cm:content")
                .setProperties(properties).build();
        RepoEvent<EventData<NodeResource>> repoEvent = RepoEvent.<EventData<NodeResource>> builder()
                .setData(EventData.<NodeResource> builder().setResource(resource).build())
                .setType(EventType.NODE_UPDATED.getType())
                .setId("reindex")
                .setTime(ZonedDateTime.now())
                .build();
        return ReindexingEvent.builder().withRepoEvent(repoEvent).withNodeDbId(nodeDbId).build();
    }

    static Map<String, Serializable> propertiesOf(ReindexingEvent event) {
        return event.getRepoEvent().getData().getResource().getProperties();
    }
}
