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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import fr.becpg.search.indexer.closure.ClosureFields;
import fr.becpg.search.indexer.closure.EntityDocumentGateway;
import fr.becpg.search.indexer.closure.EntityDocumentWriter;
import fr.becpg.search.indexer.closure.EntityNode;
import fr.becpg.search.indexer.embedding.EmbeddingMappingBuilder;

/**
 * Handles the nodes a chunk deleted or archived: finds the entities owning the removed data list lines and clears the beCPG fields of the archived entities.
 * <p>
 * A removed line has no parent in the database any more (purged: {@code sys:deleted}; archived: below the archive root), so its entity is found in the index, by the {@value DatalistType#LINE_ID_FIELD} of its nested element, with one {@code nested} search per chunk. An archived entity keeps its document ({@code ALIVE=false}) with every upstream field; its beCPG fields are cleared so it no longer matches a data list, closure or vector search. A purged entity needs nothing: the upstream tombstone replaces its whole document.
 */
public class RemovedNodeHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(RemovedNodeHandler.class);

    private final DatalistLineReader lineReader;
    private final EntityDocumentGateway gateway;
    private final EntityDocumentWriter writer;
    private final RemovalSettings settings;

    /**
     * The fields the removals look at.
     *
     * @param lineIdPaths the full paths of the line references, one per nested list type
     * @param clearedFields the values written to an archived entity document, by field
     */
    public record RemovalSettings(List<String> lineIdPaths, Map<String, Object> clearedFields) {

        /**
         * @param lineIdPaths the full paths of the line references, one per nested list type
         * @param clearedFields the values written to an archived entity document, by field; null values allowed
         */
        public RemovalSettings {
            lineIdPaths = List.copyOf(lineIdPaths);
            clearedFields = Collections.unmodifiableMap(new LinkedHashMap<>(clearedFields));
        }

        /**
         * @param model the nested list types
         * @param closures whether the closure fields are written
         * @param embedding whether the vector fields are written
         * @return the settings: every nested list and closure emptied, the vector fields set to null
         */
        public static RemovalSettings of(DatalistModel model, boolean closures, boolean embedding) {
            List<String> paths = new ArrayList<>();
            Map<String, Object> cleared = new LinkedHashMap<>();
            for (DatalistType type : model.types()) {
                paths.add(type.lineIdPath());
                cleared.put(type.fieldName(), List.of());
            }
            if (closures) {
                ClosureFields.allFields().forEach(field -> cleared.put(field, List.of()));
            }
            if (embedding) {
                List.of(EmbeddingMappingBuilder.VECTOR_FIELD, EmbeddingMappingBuilder.ASPECTS_FIELD, EmbeddingMappingBuilder.MODEL_FIELD,
                        EmbeddingMappingBuilder.HASH_FIELD).forEach(field -> cleared.put(field, null));
            }
            return new RemovalSettings(paths, cleared);
        }
    }

    /**
     * @param lineReader the database reads
     * @param gateway the search engine calls
     * @param writer the bulk writer of partial updates
     * @param settings the fields the removals look at
     */
    public RemovedNodeHandler(DatalistLineReader lineReader, EntityDocumentGateway gateway, EntityDocumentWriter writer,
            RemovalSettings settings) {
        this.lineReader = lineReader;
        this.gateway = gateway;
        this.writer = writer;
        this.settings = settings;
    }

    /**
     * Finds the live nodes whose documents nest one of the removed nodes as a data list line.
     *
     * @param index the index or alias name
     * @param removedUuids the uuids of the deleted or archived nodes
     * @return the database ids of these nodes in the configured store, the removed nodes excluded
     * @throws UncheckedIOException if the search engine cannot be reached
     */
    public List<Long> ownersOfRemovedLines(String index, Collection<String> removedUuids) {
        if (removedUuids.isEmpty() || settings.lineIdPaths().isEmpty()) {
            return List.of();
        }
        List<String> owners = new ArrayList<>(findLineOwners(index, removedUuids));
        owners.removeAll(removedUuids);
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("{} entity documents nest one of {} removed nodes", owners.size(), removedUuids.size());
        }
        return owners.isEmpty() ? List.of() : lineReader.nodeIdsByUuid(owners);
    }

    /**
     * @param archivedIds the database ids of the nodes moved to the trashcan
     * @param ids the qname ids of the chunk
     * @return the archived entities among them
     */
    public List<EntityNode> archivedEntities(Collection<Long> archivedIds, QNameIds ids) {
        return archivedIds.isEmpty() ? List.of() : lineReader.archivedEntitiesOf(archivedIds, ids);
    }

    /**
     * Clears the beCPG fields of archived entity documents with a partial update.
     *
     * @param index the index or alias name
     * @param entities the archived entities
     * @throws UncheckedIOException if a bulk failed
     */
    public void clear(String index, List<EntityNode> entities) {
        if (entities.isEmpty() || settings.clearedFields().isEmpty()) {
            return;
        }
        Map<Long, Map<String, Object>> fields = new LinkedHashMap<>();
        for (EntityNode entity : entities) {
            fields.put(entity.id(), settings.clearedFields());
        }
        writer.write(index, EntityDocumentWriter.documentsOf(entities, fields));
        LOGGER.debug("Cleared the beCPG fields of {} archived entities", entities.size());
    }

    private List<String> findLineOwners(String index, Collection<String> removedUuids) {
        List<String> lineRefs = new ArrayList<>(removedUuids.size());
        for (String uuid : removedUuids) {
            lineRefs.add(lineReader.nodeRef(uuid));
        }
        try {
            return gateway.findByNestedValues(index, settings.lineIdPaths(), lineRefs, lineRefs.size());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot find the entities of " + lineRefs.size() + " removed nodes", e);
        }
    }
}
