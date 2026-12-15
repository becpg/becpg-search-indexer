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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;

/**
 * Reads the stores of the repository database: whether any tenant store exists, and the store of a set of nodes.
 */
public class TenantStoreReader {

    static final String COUNT_TENANT_STORES = "select count(*) from alf_store where identifier like '@%'";
    static final String STORES_OF_NODES = "select n.id, s.identifier from alf_node n join alf_store s on s.id = n.store_id"
            + " where n.id in (:ids)";

    private static final String IDS = "ids";
    private static final String NODE_ID = "id";
    private static final String STORE_IDENTIFIER = "identifier";

    private final NamedParameterJdbcOperations jdbc;
    private final int batchSize;

    /**
     * @param jdbc the repository database
     * @param batchSize the most node ids per query
     */
    public TenantStoreReader(NamedParameterJdbcOperations jdbc, int batchSize) {
        this.jdbc = jdbc;
        this.batchSize = Math.max(1, batchSize);
    }

    /**
     * @return whether the repository has at least one tenant store
     */
    public boolean hasTenantStores() {
        Long count = jdbc.getJdbcOperations().queryForObject(COUNT_TENANT_STORES, Long.class);
        return count != null && count > 0;
    }

    /**
     * @param nodeIds node database ids
     * @return the store identifier of each node found
     */
    public Map<Long, String> storeIdentifiersOf(Collection<Long> nodeIds) {
        Map<Long, String> identifiers = new HashMap<>();
        List<Long> ids = new ArrayList<>(nodeIds);
        for (int from = 0; from < ids.size(); from += batchSize) {
            List<Long> batch = ids.subList(from, Math.min(ids.size(), from + batchSize));
            jdbc.query(STORES_OF_NODES, new MapSqlParameterSource(IDS, batch),
                    row -> {
                        identifiers.put(row.getLong(NODE_ID), row.getString(STORE_IDENTIFIER));
                    });
        }
        return identifiers;
    }
}
