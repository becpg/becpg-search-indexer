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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

/**
 * Builds the SQL that reads the peer associations of a chunk of source nodes in one round trip per partition.
 * <p>
 * Portable SQL (MySQL 8 first): the association type is resolved by joining {@code alf_qname} and {@code alf_namespace}, and only the targets living in the configured store are kept. The ordering by {@code assoc_index} gives the values in the order the repository returns them from {@code NodeService.getTargetAssocs}; the {@code (source_node_id, type_qname_id, assoc_index)} index of {@code alf_node_assoc} serves it.
 */
public class NodeAssociationQuery {

    /** Named parameter holding the source node ids. */
    static final String PARAM_SOURCE_IDS = "sourceIds";

    /** Named parameter holding the store protocol of the targets. */
    static final String PARAM_PROTOCOL = "protocol";

    /** Named parameter holding the store identifier of the targets. */
    static final String PARAM_IDENTIFIER = "identifier";

    private static final String STORE_SEPARATOR = "://";

    private static final String SQL = """
            SELECT a.source_node_id, ns.uri, q.local_name, s.protocol, s.identifier, t.uuid
            FROM alf_node_assoc a
            JOIN alf_qname q ON q.id = a.type_qname_id
            JOIN alf_namespace ns ON ns.id = q.ns_id
            JOIN alf_node t ON t.id = a.target_node_id
            JOIN alf_store s ON s.id = t.store_id
            WHERE a.source_node_id IN (:sourceIds)
              AND s.protocol = :protocol
              AND s.identifier = :identifier
            ORDER BY a.source_node_id, a.type_qname_id, a.assoc_index, a.id
            """;

    private final String targetProtocol;
    private final String targetIdentifier;
    private final int batchSize;

    /**
     * @param targetStore the only store whose targets are kept, as {@code protocol://identifier}
     * @param batchSize the maximum number of ids bound in one {@code IN} list
     * @throws IllegalArgumentException if the store is not {@code protocol://identifier} or the batch size is not positive
     */
    public NodeAssociationQuery(String targetStore, int batchSize) {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("The association query batch size must be positive: " + batchSize);
        }
        String[] storeParts = splitStore(targetStore);
        this.targetProtocol = storeParts[0];
        this.targetIdentifier = storeParts[1];
        this.batchSize = batchSize;
    }

    /**
     * @return the SQL selecting the associations of the bound source nodes
     */
    public String sql() {
        return SQL;
    }

    /**
     * Binds one partition of source node ids.
     *
     * @param sourceNodeIds the source node ids, at most {@link #partition(Collection) one partition}
     * @return the named parameters of {@link #sql()}
     */
    public MapSqlParameterSource parameters(Collection<Long> sourceNodeIds) {
        return new MapSqlParameterSource()
                .addValue(PARAM_SOURCE_IDS, new ArrayList<>(sourceNodeIds))
                .addValue(PARAM_PROTOCOL, targetProtocol)
                .addValue(PARAM_IDENTIFIER, targetIdentifier);
    }

    /**
     * Splits the ids so no {@code IN} list exceeds the batch size.
     *
     * @param sourceNodeIds the ids of a whole chunk
     * @return the partitions, empty when there is no id
     */
    public List<List<Long>> partition(Collection<Long> sourceNodeIds) {
        List<Long> ids = new ArrayList<>(sourceNodeIds);
        List<List<Long>> partitions = new ArrayList<>();
        for (int start = 0; start < ids.size(); start += batchSize) {
            partitions.add(ids.subList(start, Math.min(start + batchSize, ids.size())));
        }
        return partitions;
    }

    private static String[] splitStore(String targetStore) {
        String[] parts = targetStore == null ? new String[0] : targetStore.split(STORE_SEPARATOR, -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new IllegalArgumentException("The association target store must read protocol://identifier: " + targetStore);
        }
        return parts;
    }
}
