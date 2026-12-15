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
package fr.becpg.search.indexer.closure;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sends partial updates of entity documents in bulks of bounded size.
 */
public class EntityDocumentWriter {

    private final EntityDocumentGateway gateway;
    private final int batchSize;

    /**
     * @param gateway the search engine calls
     * @param batchSize the maximum number of documents of one bulk
     * @throws IllegalArgumentException if the batch size is not positive
     */
    public EntityDocumentWriter(EntityDocumentGateway gateway, int batchSize) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("The update batch size must be positive: " + batchSize);
        }
        this.gateway = gateway;
        this.batchSize = batchSize;
    }

    /**
     * Writes the fields of the documents.
     *
     * @param index the index or alias name
     * @param documents the fields to merge, by document id
     * @throws UncheckedIOException if a bulk failed
     */
    public void write(String index, Map<String, Map<String, Object>> documents) {
        for (List<String> ids : Partitions.of(documents.keySet(), batchSize)) {
            Map<String, Map<String, Object>> bulk = new LinkedHashMap<>();
            for (String id : ids) {
                bulk.put(id, documents.get(id));
            }
            send(index, bulk);
        }
    }

    /**
     * @param nodes the entities written
     * @param valuesByNode the field values by entity id
     * @return the documents to write, by uuid
     */
    public static Map<String, Map<String, Object>> documentsOf(Collection<EntityNode> nodes,
            Map<Long, ? extends Map<String, ?>> valuesByNode) {
        Map<String, Map<String, Object>> documents = new LinkedHashMap<>();
        for (EntityNode node : nodes) {
            Map<String, ?> values = valuesByNode.get(node.id());
            if (values != null) {
                documents.computeIfAbsent(node.uuid(), uuid -> new LinkedHashMap<>()).putAll(values);
            }
        }
        return documents;
    }

    /**
     * @param nodes some entities
     * @return their database ids, in order
     */
    public static List<Long> idsOf(Collection<EntityNode> nodes) {
        List<Long> ids = new ArrayList<>(nodes.size());
        for (EntityNode node : nodes) {
            ids.add(node.id());
        }
        return ids;
    }

    private void send(String index, Map<String, Map<String, Object>> bulk) {
        try {
            gateway.partialUpdate(index, bulk);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write the beCPG fields of " + bulk.size() + " documents", e);
        }
    }
}
