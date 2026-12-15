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

import java.util.ArrayList;
import java.util.Collection;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

/**
 * Builds the SQL of the closures, MySQL 8 first ({@code WITH RECURSIVE}, {@code UNION DISTINCT}).
 * <p>
 * An entity reaches its lines through {@code entity -bcpg:entityLists-> folder -cm:contains-> list -cm:contains-> line}; a line reaches a component through a peer association ({@code alf_node_assoc}). The where-used closure follows that path from every component again, with the same association, until no new node appears: {@code UNION DISTINCT} on {@code (root, node, association)} stops on cycles. Every join runs on an indexed column ({@code alf_child_assoc.parent_node_id}, {@code child_node_id}, {@code alf_node_assoc.source_node_id}, {@code (target_node_id, type_qname_id)}).
 */
public class ClosureQuery {

    static final String PARAM_NODE_IDS = "nodeIds";
    static final String PARAM_UUIDS = "uuids";
    static final String PARAM_ENTITY_LISTS = "entityListsId";
    static final String PARAM_KIND_IDS = "kindIds";
    static final String PARAM_LINE_ASSOC_IDS = "lineAssocIds";
    static final String PARAM_PRODUCT_SPECIFICATIONS = "productSpecificationsId";
    static final String PARAM_PROTOCOL = "protocol";
    static final String PARAM_IDENTIFIER = "identifier";
    static final String PARAM_LIMIT = "limit";

    private static final String STORE_SEPARATOR = "://";

    /** Every node below the bound roots, by where-used kind: the one recursive query of a chunk. */
    static final String DESCENDANTS_SQL = """
            WITH RECURSIVE closure_edge (root_id, node_id, kind_id) AS (
                SELECT ea.parent_node_id, a.target_node_id, a.type_qname_id
                FROM alf_child_assoc ea
                JOIN alf_child_assoc la ON la.parent_node_id = ea.child_node_id
                JOIN alf_child_assoc ia ON ia.parent_node_id = la.child_node_id
                JOIN alf_node_assoc a ON a.source_node_id = ia.child_node_id
                WHERE ea.parent_node_id IN (:nodeIds)
                  AND ea.type_qname_id = :entityListsId
                  AND a.type_qname_id IN (:kindIds)
                UNION DISTINCT
                SELECT c.root_id, a.target_node_id, a.type_qname_id
                FROM closure_edge c
                JOIN alf_child_assoc ea ON ea.parent_node_id = c.node_id AND ea.type_qname_id = :entityListsId
                JOIN alf_child_assoc la ON la.parent_node_id = ea.child_node_id
                JOIN alf_child_assoc ia ON ia.parent_node_id = la.child_node_id
                JOIN alf_node_assoc a ON a.source_node_id = ia.child_node_id AND a.type_qname_id = c.kind_id
            )
            SELECT c.root_id, c.kind_id, s.protocol, s.identifier, n.uuid
            FROM closure_edge c
            JOIN alf_node n ON n.id = c.node_id
            JOIN alf_store s ON s.id = n.store_id
            WHERE s.protocol = :protocol AND s.identifier = :identifier
            ORDER BY c.root_id, c.kind_id, n.uuid
            """;

    /** Every entity above the bound nodes, through the where-used associations, each kind followed by itself. */
    static final String ANCESTORS_SQL = """
            WITH RECURSIVE ancestor (node_id, kind_id) AS (
                SELECT ea.parent_node_id, a.type_qname_id
                FROM alf_node_assoc a
                JOIN alf_child_assoc ia ON ia.child_node_id = a.source_node_id
                JOIN alf_child_assoc la ON la.child_node_id = ia.parent_node_id
                JOIN alf_child_assoc ea ON ea.child_node_id = la.parent_node_id AND ea.type_qname_id = :entityListsId
                WHERE a.target_node_id IN (:nodeIds)
                  AND a.type_qname_id IN (:kindIds)
                UNION DISTINCT
                SELECT ea.parent_node_id, a.type_qname_id
                FROM ancestor p
                JOIN alf_node_assoc a ON a.target_node_id = p.node_id AND a.type_qname_id = p.kind_id
                JOIN alf_child_assoc ia ON ia.child_node_id = a.source_node_id
                JOIN alf_child_assoc la ON la.child_node_id = ia.parent_node_id
                JOIN alf_child_assoc ea ON ea.child_node_id = la.parent_node_id AND ea.type_qname_id = :entityListsId
            )
            SELECT DISTINCT n.id, n.uuid
            FROM ancestor p
            JOIN alf_node n ON n.id = p.node_id
            JOIN alf_store s ON s.id = n.store_id
            WHERE s.protocol = :protocol AND s.identifier = :identifier
            ORDER BY n.id
            LIMIT :limit
            """;

    /** The collections and specifications pointing at the bound products: line owners, then assigned specifications. */
    static final String REFERENCES_SQL = """
            SELECT a.target_node_id, a.type_qname_id, s.protocol, s.identifier, o.uuid
            FROM alf_node_assoc a
            JOIN alf_child_assoc ia ON ia.child_node_id = a.source_node_id
            JOIN alf_child_assoc la ON la.child_node_id = ia.parent_node_id
            JOIN alf_child_assoc ea ON ea.child_node_id = la.parent_node_id AND ea.type_qname_id = :entityListsId
            JOIN alf_node o ON o.id = ea.parent_node_id
            JOIN alf_store s ON s.id = o.store_id
            WHERE a.target_node_id IN (:nodeIds)
              AND a.type_qname_id IN (:lineAssocIds)
              AND s.protocol = :protocol AND s.identifier = :identifier
            UNION ALL
            SELECT a.source_node_id, a.type_qname_id, s.protocol, s.identifier, t.uuid
            FROM alf_node_assoc a
            JOIN alf_node t ON t.id = a.target_node_id
            JOIN alf_store s ON s.id = t.store_id
            WHERE a.source_node_id IN (:nodeIds)
              AND a.type_qname_id = :productSpecificationsId
              AND s.protocol = :protocol AND s.identifier = :identifier
            """;

    /** The products whose collection or specification fields depend on the bound collections and specifications. */
    static final String DEPENDENTS_SQL = """
            SELECT n.id, n.uuid
            FROM (
                SELECT a.target_node_id AS node_id
                FROM alf_child_assoc ea
                JOIN alf_child_assoc la ON la.parent_node_id = ea.child_node_id
                JOIN alf_child_assoc ia ON ia.parent_node_id = la.child_node_id
                JOIN alf_node_assoc a ON a.source_node_id = ia.child_node_id
                WHERE ea.parent_node_id IN (:nodeIds)
                  AND ea.type_qname_id = :entityListsId
                  AND a.type_qname_id IN (:lineAssocIds)
                UNION
                SELECT a.source_node_id
                FROM alf_node_assoc a
                WHERE a.target_node_id IN (:nodeIds)
                  AND a.type_qname_id = :productSpecificationsId
            ) d
            JOIN alf_node n ON n.id = d.node_id
            JOIN alf_store s ON s.id = n.store_id
            WHERE s.protocol = :protocol AND s.identifier = :identifier
            ORDER BY n.id
            LIMIT :limit
            """;

    /** The database ids of documents found in the index by uuid. */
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
    public ClosureQuery(String store, int batchSize) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("The closure query batch size must be positive: " + batchSize);
        }
        String[] parts = store == null ? new String[0] : store.split(STORE_SEPARATOR, -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new IllegalArgumentException("The closure store must read protocol://identifier: " + store);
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
     * @param rootIds the entities whose closures are read, at most one partition
     * @param ids the qname ids of the chunk
     * @return the parameters of {@link #DESCENDANTS_SQL}
     */
    public MapSqlParameterSource descendants(Collection<Long> rootIds, ClosureQNameIds ids) {
        return storeParameters().addValue(PARAM_NODE_IDS, new ArrayList<>(rootIds))
                .addValue(PARAM_ENTITY_LISTS, ids.entityListsId())
                .addValue(PARAM_KIND_IDS, ids.kindIdList());
    }

    /**
     * @param nodeIds the components whose ancestors are looked for, at most one partition
     * @param ids the qname ids of the chunk
     * @param limit the maximum number of ancestors returned
     * @return the parameters of {@link #ANCESTORS_SQL}
     */
    public MapSqlParameterSource ancestors(Collection<Long> nodeIds, ClosureQNameIds ids, int limit) {
        return descendants(nodeIds, ids).addValue(PARAM_LIMIT, limit);
    }

    /**
     * @param nodeIds the products whose collections and specifications are read, at most one partition
     * @param ids the qname ids of the chunk
     * @return the parameters of {@link #REFERENCES_SQL}
     */
    public MapSqlParameterSource references(Collection<Long> nodeIds, ClosureQNameIds ids) {
        return storeParameters().addValue(PARAM_NODE_IDS, new ArrayList<>(nodeIds))
                .addValue(PARAM_ENTITY_LISTS, ids.entityListsId())
                .addValue(PARAM_LINE_ASSOC_IDS, ids.referenceLineIds())
                .addValue(PARAM_PRODUCT_SPECIFICATIONS, ids.productSpecificationsId());
    }

    /**
     * @param ownerIds the collections and specifications that changed, at most one partition
     * @param ids the qname ids of the chunk
     * @param limit the maximum number of products returned
     * @return the parameters of {@link #DEPENDENTS_SQL}
     */
    public MapSqlParameterSource dependents(Collection<Long> ownerIds, ClosureQNameIds ids, int limit) {
        return references(ownerIds, ids).addValue(PARAM_LIMIT, limit);
    }

    /**
     * @param uuids the uuids of documents, at most one partition
     * @return the parameters of {@link #NODES_BY_UUID_SQL}
     */
    public MapSqlParameterSource nodesByUuid(Collection<String> uuids) {
        return storeParameters().addValue(PARAM_UUIDS, new ArrayList<>(uuids));
    }

    /**
     * @param uuid the uuid of a node of the configured store
     * @return its node reference, as written in the closure fields
     */
    public String nodeRef(String uuid) {
        return String.join("", protocol, STORE_SEPARATOR, identifier, "/", uuid);
    }

    private MapSqlParameterSource storeParameters() {
        return new MapSqlParameterSource().addValue(PARAM_PROTOCOL, protocol).addValue(PARAM_IDENTIFIER, identifier);
    }
}
