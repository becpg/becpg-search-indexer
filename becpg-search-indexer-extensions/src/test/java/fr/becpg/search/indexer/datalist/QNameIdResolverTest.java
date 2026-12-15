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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import org.alfresco.database.connector.PrefixUriMapper;

import fr.becpg.search.indexer.closure.ClosureQNameIds;

class QNameIdResolverTest {

    private static final String BECPG_URI = "http://www.bcpg.fr/model/becpg/1.0";

    private final NamedParameterJdbcOperations jdbc = mock(NamedParameterJdbcOperations.class);
    private final PrefixUriMapper prefixes = uri -> BECPG_URI.equals(uri) ? "bcpg" : null;
    private final QNameIdResolver resolver = new QNameIdResolver(jdbc, () -> prefixes);

    @Test
    void keepsTheRequestedNamesOfAKnownNamespace() throws SQLException {
        doAnswer(invocation -> {
            RowCallbackHandler handler = invocation.getArgument(2);
            handler.processRow(row(1L, BECPG_URI, "nutList"));
            handler.processRow(row(2L, "http://other", "nutList"));
            handler.processRow(row(3L, BECPG_URI, "ingList"));
            return null;
        }).when(jdbc).query(eq(QNameIdResolver.SQL), any(SqlParameterSource.class), any(RowCallbackHandler.class));

        QNameIds ids = resolver.resolve(List.of("bcpg:nutList"));

        assertThat(ids.id("bcpg:nutList")).isEqualTo(1L);
        assertThat(ids.id("bcpg:ingList")).isEqualTo(ClosureQNameIds.UNKNOWN);
        assertThat(ids.name(1L)).contains("bcpg:nutList");
    }

    @Test
    void noNameRunsNoQuery() {
        resolver.resolve(List.of());

        verify(jdbc, never()).query(any(String.class), any(SqlParameterSource.class), any(RowCallbackHandler.class));
    }

    @Test
    void bindsDistinctLocalNames() {
        assertThat(QNameIdResolver.localNamesOf(List.of("bcpg:sort", "pack:sort", "bcpg:nutList"))).containsExactly("sort",
                "nutList");
    }

    @Test
    void anInListIsNeverEmpty() {
        QNameIds ids = new QNameIds(Map.of("bcpg:nutList", 1L));

        assertThat(ids.ids(List.of("bcpg:ingList"))).containsExactly(ClosureQNameIds.UNKNOWN);
        assertThat(ids.ids(List.of("bcpg:nutList", "bcpg:ingList"))).containsExactly(1L);
    }

    private static ResultSet row(long id, String uri, String localName) throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.getLong(1)).thenReturn(id);
        when(resultSet.getString(2)).thenReturn(uri);
        when(resultSet.getString(3)).thenReturn(localName);
        return resultSet;
    }
}
