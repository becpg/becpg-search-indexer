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
package fr.becpg.search.indexer.acl;

import java.util.Collections;

/**
 * Read-only SQL of the ACL tracker (MySQL 8, standard Alfresco schema).
 * <p>
 * Every query pages with a keyset on an indexed column so a page costs the same whatever its position:
 * <ul>
 * <li>{@code alf_acl_change_set}: {@code idx_alf_acs_ctms (commit_time_ms)}, InnoDB appends the primary
 * key, so {@code (commit_time_ms, id)} is read in index order;</li>
 * <li>{@code alf_access_control_list}: {@code fk_alf_acl_acs (acl_change_set)} plus the primary key;</li>
 * <li>{@code alf_node}: {@code fk_alf_node_acl (acl_id)} plus the primary key, filtered on the indexed
 * stores, so a folder ACL shared by millions of nodes is read page by page without sorting.</li>
 * </ul>
 */
public final class AclChangeSql {

    /** Ids of the stores the indexer covers: the same {@code SpacesStore} filter as the connector. */
    public static final String SELECT_INDEXED_STORE_IDS = """
            SELECT id FROM alf_store
            WHERE identifier = 'SpacesStore' AND protocol IN ('workspace', 'archive')
            ORDER BY id""";

    /**
     * Next page of committed change sets in the window, after the keyset {@code (commit_time_ms, id)}.
     * Parameters: from, to, last commit time, last id, limit.
     */
    public static final String SELECT_CHANGE_SETS_PAGE = """
            SELECT id, commit_time_ms FROM alf_acl_change_set
            WHERE commit_time_ms >= ? AND commit_time_ms < ? AND (commit_time_ms, id) > (?, ?)
            ORDER BY commit_time_ms, id
            LIMIT ?""";

    /** Next page of ACLs last stamped by a change set. Parameters: change set id, last ACL id, limit. */
    public static final String SELECT_ACL_IDS_BY_CHANGE_SET = """
            SELECT id FROM alf_access_control_list
            WHERE acl_change_set = ? AND id > ?
            ORDER BY id
            LIMIT ?""";

    /** Commit time of the latest ACL change set, for lag reporting. */
    public static final String SELECT_LATEST_CHANGE_SET_COMMIT_TIME = "SELECT MAX(commit_time_ms) FROM alf_acl_change_set";

    private static final String NODE_IDS_BY_ACL_TEMPLATE = """
            SELECT id FROM alf_node
            WHERE acl_id = ? AND store_id IN (%s) AND id > ?
            ORDER BY id
            LIMIT ?""";
    private static final String PLACEHOLDER = "?";
    private static final String PLACEHOLDER_SEPARATOR = ", ";

    private AclChangeSql() {
    }

    /**
     * Builds the query reading the next page of nodes pointing at an ACL.
     * Parameters: ACL id, each store id, last node id, limit.
     *
     * @param storeCount number of store ids bound in the {@code IN} list
     * @return the SQL text
     * @throws IllegalArgumentException if {@code storeCount} is not positive
     */
    public static String selectNodeIdsByAcl(int storeCount) {
        if (storeCount <= 0) {
            throw new IllegalArgumentException("At least one store id is required, got " + storeCount);
        }
        String placeholders = String.join(PLACEHOLDER_SEPARATOR, Collections.nCopies(storeCount, PLACEHOLDER));
        return NODE_IDS_BY_ACL_TEMPLATE.formatted(placeholders);
    }
}
