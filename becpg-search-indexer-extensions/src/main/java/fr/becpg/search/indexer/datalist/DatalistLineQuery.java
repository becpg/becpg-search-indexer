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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

import fr.becpg.search.indexer.filter.DuplicateWriteFilter;

/**
 * Builds the SQL reading the data list lines of entities and finding the entity of a changed line, MySQL 8 first.
 * <p>
 * An entity reaches its lines through {@code entity -bcpg:entityLists-> folder -cm:contains-> list -cm:contains-> line}. The lines are selected by item type, their values by qname id, so each query reads only the configured fields; every join runs on an indexed column.
 */
public class DatalistLineQuery {

    static final String PARAM_NODE_IDS = "nodeIds";
    static final String PARAM_ENTITY_LISTS = "entityListsId";
    static final String PARAM_TYPE_IDS = "typeIds";
    static final String PARAM_FIELD_IDS = "fieldIds";
    static final String PARAM_PROTOCOL = "protocol";
    static final String PARAM_IDENTIFIER = "identifier";
    static final String PARAM_UUIDS = "uuids";

    private static final String STORE_SEPARATOR = "://";
    private static final String PATH_SEPARATOR = "/";

    /** The bound nodes that are entities, and the entities owning the bound nodes that are data list lines. */
    static final String ENTITIES_SQL = """
            SELECT n.id, n.uuid
            FROM (
                SELECT ea.parent_node_id AS node_id
                FROM alf_child_assoc ea
                WHERE ea.parent_node_id IN (:nodeIds)
                  AND ea.type_qname_id = :entityListsId
                UNION
                SELECT ea.parent_node_id
                FROM alf_child_assoc ia
                JOIN alf_child_assoc la ON la.child_node_id = ia.parent_node_id
                JOIN alf_child_assoc ea ON ea.child_node_id = la.parent_node_id AND ea.type_qname_id = :entityListsId
                WHERE ia.child_node_id IN (:nodeIds)
            ) e
            JOIN alf_node n ON n.id = e.node_id
            JOIN alf_store s ON s.id = n.store_id
            WHERE s.protocol = :protocol AND s.identifier = :identifier
            """;

    private static final String LINES_OF_ENTITIES = """
            FROM alf_child_assoc ea
            JOIN alf_child_assoc la ON la.parent_node_id = ea.child_node_id
            JOIN alf_child_assoc ia ON ia.parent_node_id = la.child_node_id
            JOIN alf_node i ON i.id = ia.child_node_id
            """;

    private static final String LINE_FILTER = """
            WHERE ea.parent_node_id IN (:nodeIds)
              AND ea.type_qname_id = :entityListsId
              AND i.type_qname_id IN (:typeIds)
            """;

    /** The lines of the bound entities whose type is nested. */
    static final String LINES_SQL = "SELECT ea.parent_node_id, i.id, i.type_qname_id, i.uuid\n" + LINES_OF_ENTITIES + LINE_FILTER
            + "ORDER BY ea.parent_node_id, i.type_qname_id, i.id\n";

    /** The configured property values of those lines; multi-valued and multilingual values come as several rows. */
    static final String LINE_PROPERTIES_SQL = """
            SELECT i.id, p.qname_id, p.persisted_type_n, p.boolean_value, p.long_value, p.float_value, p.double_value,
                   p.string_value
            """ + LINES_OF_ENTITIES + "JOIN alf_node_properties p ON p.node_id = i.id\n" + LINE_FILTER
            + "  AND p.qname_id IN (:fieldIds)\nORDER BY i.id, p.qname_id, p.list_index, p.locale_id\n";

    /** The configured peer associations of those lines, targets of the configured store only, in association order. */
    static final String LINE_ASSOCIATIONS_SQL = """
            SELECT i.id, a.type_qname_id, s.protocol, s.identifier, t.uuid
            """ + LINES_OF_ENTITIES + """
            JOIN alf_node_assoc a ON a.source_node_id = i.id
            JOIN alf_node t ON t.id = a.target_node_id
            JOIN alf_store s ON s.id = t.store_id
            """ + LINE_FILTER + """
              AND a.type_qname_id IN (:fieldIds)
              AND s.protocol = :protocol AND s.identifier = :identifier
            ORDER BY i.id, a.type_qname_id, a.assoc_index, a.id
            """;

    /** The nodes of the bound store with the bound uuids. */
    static final String NODES_BY_UUID_SQL = """
            SELECT n.id, n.uuid
            FROM alf_node n
            JOIN alf_store s ON s.id = n.store_id
            WHERE n.uuid IN (:uuids)
              AND s.protocol = :protocol AND s.identifier = :identifier
            """;

    private final String protocol;
    private final String identifier;
    private final int batchSize;

    /**
     * @param store the only store whose nodes are written, as {@code protocol://identifier}
     * @param batchSize the maximum number of ids bound in one {@code IN} list
     * @throws IllegalArgumentException if the store is not {@code protocol://identifier} or the batch size is not positive
     */
    public DatalistLineQuery(String store, int batchSize) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("The data list query batch size must be positive: " + batchSize);
        }
        String[] parts = store == null ? new String[0] : store.split(STORE_SEPARATOR, -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new IllegalArgumentException("The data list store must read protocol://identifier: " + store);
        }
        this.protocol = parts[0];
        this.identifier = parts[1];
        this.batchSize = batchSize;
    }

    /**
     * @return the maximum number of ids bound in one {@code IN} list
     */
    public int batchSize() {
        return batchSize;
    }

    /**
     * @param nodeIds nodes written by the chunk or changed lines, at most one partition
     * @param entityListsId the qname id of {@code bcpg:entityLists}
     * @return the parameters of {@link #ENTITIES_SQL}
     */
    public MapSqlParameterSource entities(Collection<Long> nodeIds, long entityListsId) {
        return new MapSqlParameterSource().addValue(PARAM_NODE_IDS, new ArrayList<>(nodeIds))
                .addValue(PARAM_ENTITY_LISTS, entityListsId)
                .addValue(PARAM_PROTOCOL, protocol)
                .addValue(PARAM_IDENTIFIER, identifier);
    }

    /**
     * @param nodeIds archived nodes, at most one partition
     * @param entityListsId the qname id of {@code bcpg:entityLists}
     * @return the parameters of {@link #ENTITIES_SQL} on the archive store of the configured store
     */
    public MapSqlParameterSource archivedEntities(Collection<Long> nodeIds, long entityListsId) {
        return entities(nodeIds, entityListsId).addValue(PARAM_PROTOCOL, DuplicateWriteFilter.ARCHIVE_PROTOCOL);
    }

    /**
     * @param uuids the uuids of documents, at most one partition
     * @return the parameters of {@link #NODES_BY_UUID_SQL}
     */
    public MapSqlParameterSource nodesByUuid(Collection<String> uuids) {
        return new MapSqlParameterSource().addValue(PARAM_UUIDS, new ArrayList<>(uuids))
                .addValue(PARAM_PROTOCOL, protocol)
                .addValue(PARAM_IDENTIFIER, identifier);
    }

    /**
     * @param uuid the uuid of a node
     * @return its node reference in the configured store, as written in the nested elements
     */
    public String nodeRef(String uuid) {
        return String.join("", protocol, STORE_SEPARATOR, identifier, PATH_SEPARATOR, uuid);
    }

    /**
     * @param entityIds the entities whose lines are read, at most one partition
     * @param entityListsId the qname id of {@code bcpg:entityLists}
     * @param typeIds the qname ids of the nested list item types, never empty
     * @param fieldIds the qname ids of the properties or associations read, never empty
     * @return the parameters of the line queries
     */
    public MapSqlParameterSource lines(Collection<Long> entityIds, long entityListsId, List<Long> typeIds, List<Long> fieldIds) {
        return entities(entityIds, entityListsId).addValue(PARAM_TYPE_IDS, typeIds).addValue(PARAM_FIELD_IDS, fieldIds);
    }
}
