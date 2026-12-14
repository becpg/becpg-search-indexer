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

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * Read-only access to the Alfresco ACL tables. Every list method returns at most {@code limit} rows.
 */
public class AclChangeRepository {

    private static final String ID_COLUMN = "id";
    private static final String COMMIT_TIME_COLUMN = "commit_time_ms";
    private static final RowMapper<AclChangeSetRef> CHANGE_SET_MAPPER =
            (resultSet, rowNum) -> new AclChangeSetRef(resultSet.getLong(ID_COLUMN), resultSet.getLong(COMMIT_TIME_COLUMN));

    private final JdbcTemplate jdbcTemplate;

    /**
     * @param jdbcTemplate template on the Alfresco repository database
     */
    public AclChangeRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * @return ids of the workspace and archive {@code SpacesStore} stores
     */
    public List<Long> findIndexedStoreIds() {
        return jdbcTemplate.queryForList(AclChangeSql.SELECT_INDEXED_STORE_IDS, Long.class);
    }

    /**
     * Reads the next page of change sets committed in the window.
     *
     * @param window the commit-time window
     * @param after keyset of the last change set already read
     * @param limit page size
     * @return change sets ordered by commit time then id
     */
    public List<AclChangeSetRef> findChangeSets(AclChangeWindow window, AclChangeSetRef after, int limit) {
        return jdbcTemplate.query(AclChangeSql.SELECT_CHANGE_SETS_PAGE, CHANGE_SET_MAPPER, window.fromEpochMs(),
                window.toEpochMs(), after.commitTimeMs(), after.id(), limit);
    }

    /**
     * Reads the next page of ACLs whose latest change set is {@code changeSetId}.
     *
     * @param changeSetId the change set
     * @param afterAclId last ACL id already read
     * @param limit page size
     * @return ACL ids in ascending order
     */
    public List<Long> findAclIdsByChangeSet(long changeSetId, long afterAclId, int limit) {
        return jdbcTemplate.queryForList(AclChangeSql.SELECT_ACL_IDS_BY_CHANGE_SET, Long.class, changeSetId, afterAclId, limit);
    }

    /**
     * Reads the next page of indexed nodes pointing at an ACL.
     *
     * @param page the ACL, stores and keyset of the page
     * @return node ids in ascending order
     */
    public List<Long> findNodeIdsByAcl(NodePageRequest page) {
        List<Object> arguments = new ArrayList<>(page.storeIds().size() + 3);
        arguments.add(page.aclId());
        arguments.addAll(page.storeIds());
        arguments.add(page.afterNodeId());
        arguments.add(page.limit());
        return jdbcTemplate.queryForList(AclChangeSql.selectNodeIdsByAcl(page.storeIds().size()), Long.class, arguments.toArray());
    }

    /**
     * @return commit time of the latest ACL change set, empty when the table is empty
     */
    public OptionalLong findLatestChangeSetCommitTime() {
        Long latest = jdbcTemplate.queryForObject(AclChangeSql.SELECT_LATEST_CHANGE_SET_COMMIT_TIME, Long.class);
        return latest == null ? OptionalLong.empty() : OptionalLong.of(latest);
    }

    /**
     * One page request of {@link #findNodeIdsByAcl(NodePageRequest)}.
     *
     * @param aclId the ACL
     * @param storeIds the indexed stores, not empty
     * @param afterNodeId last node id already read
     * @param limit page size
     */
    public record NodePageRequest(long aclId, List<Long> storeIds, long afterNodeId, int limit) {
    }
}
