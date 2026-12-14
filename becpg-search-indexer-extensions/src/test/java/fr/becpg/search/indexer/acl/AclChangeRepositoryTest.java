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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.OptionalLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import fr.becpg.search.indexer.acl.AclChangeRepository.NodePageRequest;

class AclChangeRepositoryTest {

    private JdbcTemplate jdbcTemplate;
    private AclChangeRepository repository;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        repository = new AclChangeRepository(jdbcTemplate);
    }

    @Test
    void nodePageBindsAclThenStoresThenKeysetThenLimit() {
        when(jdbcTemplate.queryForList(AclChangeSql.selectNodeIdsByAcl(2), Long.class, 7L, 1L, 2L, 40L, 100))
                .thenReturn(List.of(41L, 42L));

        List<Long> nodeIds = repository.findNodeIdsByAcl(new NodePageRequest(7L, List.of(1L, 2L), 40L, 100));

        assertEquals(List.of(41L, 42L), nodeIds);
    }

    @Test
    void aclPageBindsChangeSetKeysetAndLimit() {
        when(jdbcTemplate.queryForList(AclChangeSql.SELECT_ACL_IDS_BY_CHANGE_SET, Long.class, 9L, 0L, 50)).thenReturn(List.of(3L));

        assertEquals(List.of(3L), repository.findAclIdsByChangeSet(9L, 0L, 50));
    }

    @Test
    @SuppressWarnings("unchecked")
    void changeSetPageBindsWindowThenKeysetThenLimit() {
        AclChangeSetRef changeSet = new AclChangeSetRef(5L, 1500L);
        when(jdbcTemplate.query(eq(AclChangeSql.SELECT_CHANGE_SETS_PAGE), any(RowMapper.class), eq(1000L), eq(2000L), eq(1200L),
                eq(4L), eq(10))).thenReturn(List.of(changeSet));

        List<AclChangeSetRef> page = repository.findChangeSets(new AclChangeWindow(1000L, 2000L), new AclChangeSetRef(4L, 1200L), 10);

        assertEquals(List.of(changeSet), page);
    }

    @Test
    void latestCommitTimeIsEmptyOnAnEmptyTable() {
        when(jdbcTemplate.queryForObject(AclChangeSql.SELECT_LATEST_CHANGE_SET_COMMIT_TIME, Long.class)).thenReturn(null);

        assertTrue(repository.findLatestChangeSetCommitTime().isEmpty());
    }

    @Test
    void latestCommitTimeIsReturned() {
        when(jdbcTemplate.queryForObject(AclChangeSql.SELECT_LATEST_CHANGE_SET_COMMIT_TIME, Long.class)).thenReturn(123L);

        assertEquals(OptionalLong.of(123L), repository.findLatestChangeSetCommitTime());
    }
}
