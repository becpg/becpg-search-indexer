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
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import fr.becpg.search.indexer.closure.ClosureCascade;
import fr.becpg.search.indexer.closure.ClosureFields;
import fr.becpg.search.indexer.closure.ClosureScope;
import fr.becpg.search.indexer.closure.EntityDocumentGateway;
import fr.becpg.search.indexer.closure.EntityDocumentWriter;
import fr.becpg.search.indexer.closure.EntityMappingRegistrar;
import fr.becpg.search.indexer.closure.EntityNode;

/**
 * Writes the nested data lists and the closures of the entities touched by a chunk, then propagates the change.
 * <p>
 * The entities touched by a chunk are the written nodes that own a {@code bcpg:entityLists} folder and the owners of the data list lines changed since the last chunk (the lines themselves are never indexed). Their fields are read from the database with a few queries per partition of ids, and written as {@code doc} partial updates, after the upstream writers: the rest of the document is neither read nor sent again.
 */
public class EntityEnrichment {

    private static final Logger LOGGER = LoggerFactory.getLogger(EntityEnrichment.class);

    private final EnrichmentParts parts;
    private final Supplier<String> indexName;
    private final List<String> requiredNames;

    /**
     * @param parts the collaborators
     * @param indexName the name of the index written by the current step
     */
    public EntityEnrichment(EnrichmentParts parts, Supplier<String> indexName) {
        this.parts = parts;
        this.indexName = indexName;
        Set<String> names = new LinkedHashSet<>(parts.lineReader().requiredNames());
        names.addAll(ClosureFields.requiredNames());
        this.requiredNames = new ArrayList<>(names);
    }

    /**
     * The collaborators of the enrichment.
     *
     * @param resolver the qname id resolver
     * @param lineReader the entity finder and data list reader
     * @param closures the closure collaborators, empty when the closures are disabled
     * @param registrar the mapping registrar
     * @param gateway the search engine calls
     * @param writer the bulk writer of partial updates
     */
    public record EnrichmentParts(QNameIdResolver resolver, DatalistLineReader lineReader, Optional<ClosureSupport> closures,
            EntityMappingRegistrar registrar, EntityDocumentGateway gateway, EntityDocumentWriter writer) {
    }

    /**
     * Enriches the entities among or owning the given nodes.
     *
     * @param nodeIds the nodes written by the chunk and the data list lines changed
     * @throws UncheckedIOException if the search engine cannot be reached
     */
    public void enrich(Collection<Long> nodeIds) {
        if (nodeIds.isEmpty()) {
            return;
        }
        String index = indexName.get();
        if (!parts.registrar().ensureMapping(index)) {
            return;
        }
        QNameIds ids = parts.resolver().resolve(requiredNames);
        List<EntityNode> entities = parts.lineReader().entitiesOf(nodeIds, ids);
        if (!entities.isEmpty()) {
            enrichEntities(index, entities, ids);
        }
    }

    private void enrichEntities(String index, List<EntityNode> entities, QNameIds ids) {
        Map<Long, Map<String, Object>> fields = fieldsOf(entities, ids);
        Set<Long> whereUsedChanged = whereUsedChanges(index, entities, fields);
        parts.writer().write(index, EntityDocumentWriter.documentsOf(entities, fields));
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Wrote the beCPG fields of {} entities, {} with a new where-used closure", entities.size(),
                    whereUsedChanged.size());
        }
        parts.closures().ifPresent(closures -> closures.cascade()
                .propagate(new ClosureCascade.CascadeRequest(index, entities, whereUsedChanged, ids.closureIds())));
    }

    private Map<Long, Map<String, Object>> fieldsOf(List<EntityNode> entities, QNameIds ids) {
        List<Long> entityIds = EntityDocumentWriter.idsOf(entities);
        Map<Long, Map<String, Object>> fields = new HashMap<>();
        parts.lineReader().read(entityIds, ids).forEach((id, values) -> fields.computeIfAbsent(id, key -> new HashMap<>())
                .putAll(values));
        parts.closures().ifPresent(closures -> closures.reader().read(entityIds, ClosureScope.ALL, ids.closureIds())
                .forEach((id, values) -> fields.computeIfAbsent(id, key -> new HashMap<>()).putAll(values)));
        return fields;
    }

    private Set<Long> whereUsedChanges(String index, List<EntityNode> entities, Map<Long, Map<String, Object>> fields) {
        if (parts.closures().isEmpty()) {
            return Set.of();
        }
        List<String> uuids = new ArrayList<>();
        for (EntityNode entity : entities) {
            uuids.add(entity.uuid());
        }
        try {
            Map<String, Map<String, List<String>>> previous = parts.gateway().readKeywordFields(index, uuids,
                    ClosureFields.whereUsedFields());
            return WhereUsedChangeDetector.changedEntities(entities, fields, previous);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the where-used fields of " + uuids.size() + " entities", e);
        }
    }
}
