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
package fr.becpg.search.indexer.assoc;

/**
 * One row of {@code alf_node_assoc} joined with the association type and the target node.
 *
 * @param sourceNodeId the database id of the source node
 * @param namespaceUri the namespace URI of the association type
 * @param localName the local name of the association type
 * @param targetProtocol the store protocol of the target node
 * @param targetIdentifier the store identifier of the target node
 * @param targetUuid the uuid of the target node
 */
public record NodeAssociation(long sourceNodeId, String namespaceUri, String localName, String targetProtocol,
        String targetIdentifier, String targetUuid) {
}
