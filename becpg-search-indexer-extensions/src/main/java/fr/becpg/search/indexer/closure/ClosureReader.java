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

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;

import fr.becpg.search.indexer.assoc.AssociationValueFormat;

/**
 * Reads the closures of many entities from the repository database, one query per partition of ids and per query kind.
 */
public class ClosureReader {

    private static final Logger LOGGER = LoggerFactory.getLogger(ClosureReader.class);

    private static final int COLUMN_NODE = 1;
    private static final int COLUMN_RELATION = 2;
    private static final int COLUMN_PROTOCOL = 3;
    private static final int COLUMN_IDENTIFIER = 4;
    private static final int COLUMN_UUID = 5;
    private static final int COLUMN_REF_UUID = 2;

    private final NamedParameterJdbcOperations jdbc;
    private final ClosureQuery query;
    private final ClosureAssembler assembler = new ClosureAssembler();

    /**
     * @param jdbc the read-only access to the repository database
     * @param query the SQL builder
     */
    public ClosureReader(NamedParameterJdbcOperations jdbc, ClosureQuery query) {
        this.jdbc = jdbc;
        this.query = query;
    }

    /**
     * Reads the closure fields of entities.
     *
     * @param nodeIds the database ids of the entities
     * @param scope the fields to compute
     * @param ids the qname ids of the chunk
     * @return the field values by entity id, every field of the scope present
     */
    public Map<Long, Map<String, List<String>>> read(Collection<Long> nodeIds, ClosureScope scope, ClosureQNameIds ids) {
        List<ClosureRow> rows = new ArrayList<>();
        for (List<Long> partition : Partitions.of(nodeIds, query.batchSize())) {
            if (scope.includesWhereUsed()) {
                rows.addAll(jdbc.query(ClosureQuery.DESCENDANTS_SQL, query.descendants(partition, ids), ClosureReader::mapRow));
            }
            if (scope.includesReferences()) {
                rows.addAll(jdbc.query(ClosureQuery.REFERENCES_SQL, query.references(partition, ids), ClosureReader::mapRow));
            }
        }
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Read {} closure values ({}) for {} entities", rows.size(), scope, nodeIds.size());
        }
        return assembler.assemble(nodeIds, scope, ids, rows);
    }

    /**
     * Finds the entities using the given components, at every level.
     *
     * @param nodeIds the database ids of the components
     * @param ids the qname ids of the chunk
     * @param limit the maximum number of entities returned
     * @return the ancestors, at most {@code limit}
     */
    public List<EntityNode> ancestors(Collection<Long> nodeIds, ClosureQNameIds ids, int limit) {
        return collectNodes(nodeIds, limit, partition -> query.ancestors(partition, ids, limit), ClosureQuery.ANCESTORS_SQL);
    }

    /**
     * Finds the products whose collection or specification fields depend on the given entities.
     *
     * @param ownerIds the database ids of changed collections and specifications
     * @param ids the qname ids of the chunk
     * @param limit the maximum number of products returned
     * @return the products, at most {@code limit}
     */
    public List<EntityNode> dependents(Collection<Long> ownerIds, ClosureQNameIds ids, int limit) {
        return collectNodes(ownerIds, limit, partition -> query.dependents(partition, ids, limit), ClosureQuery.DEPENDENTS_SQL);
    }

    /**
     * @param uuids the uuids of documents found in the index
     * @return the nodes of the configured store with these uuids
     */
    public List<EntityNode> nodesByUuid(Collection<String> uuids) {
        List<EntityNode> nodes = new ArrayList<>();
        for (List<String> partition : Partitions.of(uuids, query.batchSize())) {
            nodes.addAll(jdbc.query(ClosureQuery.NODES_BY_UUID_SQL, query.nodesByUuid(partition), ClosureReader::mapNode));
        }
        return nodes;
    }

    /**
     * @param uuid the uuid of a node of the configured store
     * @return its node reference
     */
    public String nodeRef(String uuid) {
        return query.nodeRef(uuid);
    }

    private List<EntityNode> collectNodes(Collection<Long> nodeIds, int limit, ParameterFactory parameters, String sql) {
        Map<Long, EntityNode> nodes = new LinkedHashMap<>();
        for (List<Long> partition : Partitions.of(nodeIds, query.batchSize())) {
            if (nodes.size() >= limit) {
                break;
            }
            for (EntityNode node : jdbc.query(sql, parameters.of(partition), ClosureReader::mapNode)) {
                nodes.putIfAbsent(node.id(), node);
            }
        }
        List<EntityNode> found = new ArrayList<>(nodes.values());
        return found.size() > limit ? found.subList(0, limit) : found;
    }

    private static ClosureRow mapRow(ResultSet resultSet, int rowNum) throws SQLException {
        String value = AssociationValueFormat.NODEREF.format(resultSet.getString(COLUMN_PROTOCOL),
                resultSet.getString(COLUMN_IDENTIFIER), resultSet.getString(COLUMN_UUID));
        return new ClosureRow(resultSet.getLong(COLUMN_NODE), resultSet.getLong(COLUMN_RELATION), value);
    }

    private static EntityNode mapNode(ResultSet resultSet, int rowNum) throws SQLException {
        return new EntityNode(resultSet.getLong(COLUMN_NODE), resultSet.getString(COLUMN_REF_UUID));
    }

    @FunctionalInterface
    private interface ParameterFactory {
        MapSqlParameterSource of(List<Long> partition);
    }
}
