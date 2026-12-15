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

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;

import fr.becpg.search.indexer.assoc.AssociationValueFormat;
import fr.becpg.search.indexer.closure.ClosureFields;
import fr.becpg.search.indexer.closure.EntityNode;
import fr.becpg.search.indexer.closure.Partitions;

/**
 * Reads, from the repository database, which nodes are entities and the data list lines of entities, one query per partition of ids.
 */
public class DatalistLineReader {

    private static final Logger LOGGER = LoggerFactory.getLogger(DatalistLineReader.class);

    /** {@code alf_node_properties.persisted_type_n} of the values read; the others (null, serialized) are skipped. */
    static final int PERSISTED_BOOLEAN = 1;
    static final int PERSISTED_LONG = 3;
    static final int PERSISTED_FLOAT = 4;
    static final int PERSISTED_DOUBLE = 5;
    static final int PERSISTED_STRING = 6;

    private static final int COLUMN_FIRST = 1;
    private static final int COLUMN_SECOND = 2;
    private static final int COLUMN_THIRD = 3;
    private static final int COLUMN_LINE_UUID = 4;
    private static final int COLUMN_BOOLEAN = 4;
    private static final int COLUMN_LONG = 5;
    private static final int COLUMN_FLOAT = 6;
    private static final int COLUMN_DOUBLE = 7;
    private static final int COLUMN_STRING = 8;
    private static final int COLUMN_TARGET_PROTOCOL = 3;
    private static final int COLUMN_TARGET_IDENTIFIER = 4;
    private static final int COLUMN_TARGET_UUID = 5;

    private final NamedParameterJdbcOperations jdbc;
    private final DatalistLineQuery query;
    private final DatalistModel model;
    private final NestedLineAssembler assembler;

    /**
     * @param jdbc the read-only access to the repository database
     * @param query the SQL builder
     * @param model the nested list types and their fields
     * @param assembler the nested field builder
     */
    public DatalistLineReader(NamedParameterJdbcOperations jdbc, DatalistLineQuery query, DatalistModel model,
            NestedLineAssembler assembler) {
        this.jdbc = jdbc;
        this.query = query;
        this.model = model;
        this.assembler = assembler;
    }

    /**
     * @return the {@code prefix:localName} the line queries bind: list item types, properties and associations
     */
    public List<String> requiredNames() {
        List<String> names = new ArrayList<>(model.typeNames());
        names.addAll(model.fieldNames(false));
        names.addAll(model.fieldNames(true));
        names.add(ClosureFields.ENTITY_LISTS);
        return names;
    }

    /**
     * Finds the entities among the given nodes and the entities owning the given data list lines.
     *
     * @param nodeIds nodes written by the chunk and changed lines
     * @param ids the qname ids of the chunk
     * @return the entities, each once
     */
    public List<EntityNode> entitiesOf(Collection<Long> nodeIds, QNameIds ids) {
        long entityListsId = ids.id(ClosureFields.ENTITY_LISTS);
        return findEntities(nodeIds, partition -> query.entities(partition, entityListsId));
    }

    /**
     * Finds the entities among archived nodes (trashcan): the archive keeps the hierarchy below the entity.
     *
     * @param archivedIds the database ids of archived nodes
     * @param ids the qname ids of the chunk
     * @return the archived entities, each once; their uuid is the id of their document
     */
    public List<EntityNode> archivedEntitiesOf(Collection<Long> archivedIds, QNameIds ids) {
        long entityListsId = ids.id(ClosureFields.ENTITY_LISTS);
        return findEntities(archivedIds, partition -> query.archivedEntities(partition, entityListsId));
    }

    /**
     * @param uuids the uuids of documents found in the index
     * @return the database ids of the nodes of the configured store with these uuids
     */
    public List<Long> nodeIdsByUuid(Collection<String> uuids) {
        List<Long> nodeIds = new ArrayList<>();
        for (List<String> partition : Partitions.of(uuids, query.batchSize())) {
            for (EntityNode node : jdbc.query(DatalistLineQuery.NODES_BY_UUID_SQL, query.nodesByUuid(partition),
                    DatalistLineReader::mapEntity)) {
                nodeIds.add(node.id());
            }
        }
        return nodeIds;
    }

    /**
     * @param uuid the uuid of a node
     * @return its node reference in the configured store
     */
    public String nodeRef(String uuid) {
        return query.nodeRef(uuid);
    }

    /**
     * Reads the nested data list fields of entities.
     *
     * @param entityIds the database ids of the entities
     * @param ids the qname ids of the chunk
     * @return the nested fields by entity id, every list type present; empty when no list type is configured
     */
    public Map<Long, Map<String, Object>> read(Collection<Long> entityIds, QNameIds ids) {
        if (model.isEmpty()) {
            return Map.of();
        }
        List<LineRow> lines = new ArrayList<>();
        List<LineValue> values = new ArrayList<>();
        for (List<Long> partition : Partitions.of(entityIds, query.batchSize())) {
            lines.addAll(jdbc.query(DatalistLineQuery.LINES_SQL, lineParameters(partition, ids, false), this::mapLine));
            values.addAll(readValues(partition, ids));
        }
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Read {} data list lines and {} values for {} entities", lines.size(), values.size(), entityIds.size());
        }
        return assembler.assemble(entityIds, ids, lines, values);
    }

    /**
     * @param resultSet a row of {@link DatalistLineQuery#LINE_PROPERTIES_SQL}
     * @return the stored value of the row, {@code null} when it is null or serialized
     * @throws SQLException if a column cannot be read
     */
    static Object storedValue(ResultSet resultSet) throws SQLException {
        return switch (resultSet.getInt(COLUMN_THIRD)) {
        case PERSISTED_BOOLEAN -> resultSet.getBoolean(COLUMN_BOOLEAN);
        case PERSISTED_LONG -> resultSet.getLong(COLUMN_LONG);
        case PERSISTED_FLOAT -> resultSet.getFloat(COLUMN_FLOAT);
        case PERSISTED_DOUBLE -> resultSet.getDouble(COLUMN_DOUBLE);
        case PERSISTED_STRING -> resultSet.getString(COLUMN_STRING);
        default -> null;
        };
    }

    private List<EntityNode> findEntities(Collection<Long> nodeIds, Function<List<Long>, MapSqlParameterSource> parameters) {
        Map<Long, EntityNode> entities = new LinkedHashMap<>();
        for (List<Long> partition : Partitions.of(nodeIds, query.batchSize())) {
            for (EntityNode entity : jdbc.query(DatalistLineQuery.ENTITIES_SQL, parameters.apply(partition),
                    DatalistLineReader::mapEntity)) {
                entities.putIfAbsent(entity.id(), entity);
            }
        }
        return new ArrayList<>(entities.values());
    }

    private List<LineValue> readValues(List<Long> partition, QNameIds ids) {
        List<LineValue> values = new ArrayList<>();
        for (LineValue value : jdbc.query(DatalistLineQuery.LINE_PROPERTIES_SQL, lineParameters(partition, ids, false),
                DatalistLineReader::mapProperty)) {
            if (value.value() != null) {
                values.add(value);
            }
        }
        values.addAll(jdbc.query(DatalistLineQuery.LINE_ASSOCIATIONS_SQL, lineParameters(partition, ids, true),
                DatalistLineReader::mapAssociation));
        return values;
    }

    private MapSqlParameterSource lineParameters(List<Long> partition, QNameIds ids, boolean associations) {
        return query.lines(partition, ids.id(ClosureFields.ENTITY_LISTS), ids.ids(model.typeNames()),
                ids.ids(model.fieldNames(associations)));
    }

    private static EntityNode mapEntity(ResultSet resultSet, int rowNum) throws SQLException {
        return new EntityNode(resultSet.getLong(COLUMN_FIRST), resultSet.getString(COLUMN_SECOND));
    }

    private LineRow mapLine(ResultSet resultSet, int rowNum) throws SQLException {
        return new LineRow(resultSet.getLong(COLUMN_FIRST), resultSet.getLong(COLUMN_SECOND), resultSet.getLong(COLUMN_THIRD),
                query.nodeRef(resultSet.getString(COLUMN_LINE_UUID)));
    }

    private static LineValue mapProperty(ResultSet resultSet, int rowNum) throws SQLException {
        return new LineValue(resultSet.getLong(COLUMN_FIRST), resultSet.getLong(COLUMN_SECOND), storedValue(resultSet));
    }

    private static LineValue mapAssociation(ResultSet resultSet, int rowNum) throws SQLException {
        String target = AssociationValueFormat.NODEREF.format(resultSet.getString(COLUMN_TARGET_PROTOCOL),
                resultSet.getString(COLUMN_TARGET_IDENTIFIER), resultSet.getString(COLUMN_TARGET_UUID));
        return new LineValue(resultSet.getLong(COLUMN_FIRST), resultSet.getLong(COLUMN_SECOND), target);
    }
}
