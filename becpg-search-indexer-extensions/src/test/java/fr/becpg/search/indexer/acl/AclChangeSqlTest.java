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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AclChangeSqlTest {

    private static final char PLACEHOLDER = '?';

    @Test
    void nodeQueryHasOnePlaceholderPerStorePlusAclKeysetAndLimit() {
        String sql = AclChangeSql.selectNodeIdsByAcl(2);

        assertTrue(sql.contains("store_id IN (?, ?)"));
        assertEquals(5, countPlaceholders(sql));
    }

    @Test
    void nodeQueryPagesByAclThenNodeIdInIndexOrder() {
        String sql = AclChangeSql.selectNodeIdsByAcl(1);

        assertTrue(sql.contains("acl_id = ?"));
        assertTrue(sql.contains("id > ?"));
        assertTrue(sql.contains("ORDER BY id"));
        assertTrue(sql.contains("LIMIT ?"));
    }

    @Test
    void nodeQueryRejectsAnEmptyStoreList() {
        assertThrows(IllegalArgumentException.class, () -> AclChangeSql.selectNodeIdsByAcl(0));
    }

    @Test
    void changeSetQueryIsBoundedByTheWindowAndUsesARowKeyset() {
        String sql = AclChangeSql.SELECT_CHANGE_SETS_PAGE;

        assertTrue(sql.contains("commit_time_ms >= ? AND commit_time_ms < ?"));
        assertTrue(sql.contains("(commit_time_ms, id) > (?, ?)"));
        assertTrue(sql.contains("ORDER BY commit_time_ms, id"));
        assertEquals(5, countPlaceholders(sql));
    }

    @Test
    void aclQueryReadsTheAclsOfOneChangeSet() {
        String sql = AclChangeSql.SELECT_ACL_IDS_BY_CHANGE_SET;

        assertTrue(sql.contains("acl_change_set = ?"));
        assertEquals(3, countPlaceholders(sql));
    }

    @Test
    void storeQueryMatchesTheConnectorStores() {
        assertTrue(AclChangeSql.SELECT_INDEXED_STORE_IDS.contains("identifier = 'SpacesStore'"));
        assertTrue(AclChangeSql.SELECT_INDEXED_STORE_IDS.contains("protocol IN ('workspace', 'archive')"));
    }

    private static long countPlaceholders(String sql) {
        return sql.chars().filter(character -> character == PLACEHOLDER).count();
    }
}
