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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

class ClosureReaderTest {

    private final NamedParameterJdbcOperations jdbc = mock(NamedParameterJdbcOperations.class);
    private final ClosureReader reader = new ClosureReader(jdbc, new ClosureQuery("workspace://SpacesStore", 2));

    @Test
    void readsBothQueriesPerPartitionForAllFields() {
        when(jdbc.query(any(String.class), any(SqlParameterSource.class), anyRowMapper())).thenReturn(List.of());

        reader.read(List.of(1L, 2L, 3L), ClosureScope.ALL, ClosureQueryTest.ids());

        verify(jdbc, times(2)).query(eq(ClosureQuery.DESCENDANTS_SQL), any(SqlParameterSource.class), anyRowMapper());
        verify(jdbc, times(2)).query(eq(ClosureQuery.REFERENCES_SQL), any(SqlParameterSource.class), anyRowMapper());
    }

    @Test
    void whereUsedScopeSkipsTheReferenceQuery() {
        when(jdbc.query(any(String.class), any(SqlParameterSource.class), anyRowMapper())).thenReturn(List.of());

        reader.read(List.of(1L), ClosureScope.WHERE_USED, ClosureQueryTest.ids());

        verify(jdbc, never()).query(eq(ClosureQuery.REFERENCES_SQL), any(SqlParameterSource.class), anyRowMapper());
    }

    @Test
    void mapsAClosureRowToANodeReference() throws SQLException {
        ArgumentCaptor<RowMapper<ClosureRow>> mapper = rowMapperCaptor();
        when(jdbc.query(eq(ClosureQuery.DESCENDANTS_SQL), any(SqlParameterSource.class), mapper.capture())).thenReturn(List.of());
        reader.read(List.of(1L), ClosureScope.WHERE_USED, ClosureQueryTest.ids());

        ResultSet row = mock(ResultSet.class);
        when(row.getLong(1)).thenReturn(1L);
        when(row.getLong(2)).thenReturn(20L);
        when(row.getString(3)).thenReturn("workspace");
        when(row.getString(4)).thenReturn("SpacesStore");
        when(row.getString(5)).thenReturn("u1");

        assertThat(mapper.getValue().mapRow(row, 0)).isEqualTo(new ClosureRow(1L, 20L, "workspace://SpacesStore/u1"));
    }

    @Test
    void ancestorsAreDistinctAndLimited() {
        when(jdbc.query(eq(ClosureQuery.ANCESTORS_SQL), any(SqlParameterSource.class), anyRowMapper()))
                .thenReturn(List.of(new EntityNode(5L, "a"), new EntityNode(6L, "b")), List.of(new EntityNode(5L, "a")));

        List<EntityNode> ancestors = reader.ancestors(List.of(1L, 2L, 3L), ClosureQueryTest.ids(), 10);

        assertThat(ancestors).containsExactly(new EntityNode(5L, "a"), new EntityNode(6L, "b"));
    }

    @Test
    void ancestorsStopOnceTheLimitIsReached() {
        when(jdbc.query(eq(ClosureQuery.ANCESTORS_SQL), any(SqlParameterSource.class), anyRowMapper()))
                .thenReturn(List.of(new EntityNode(5L, "a"), new EntityNode(6L, "b")));

        List<EntityNode> ancestors = reader.ancestors(List.of(1L, 2L, 3L), ClosureQueryTest.ids(), 1);

        assertThat(ancestors).containsExactly(new EntityNode(5L, "a"));
        verify(jdbc, times(1)).query(eq(ClosureQuery.ANCESTORS_SQL), any(SqlParameterSource.class), anyRowMapper());
    }

    @Test
    void noNodeRunsNoQuery() {
        assertThat(reader.nodesByUuid(List.of())).isEmpty();
        assertThat(reader.dependents(List.of(), ClosureQueryTest.ids(), 5)).isEmpty();

        verify(jdbc, never()).query(any(String.class), any(SqlParameterSource.class), anyRowMapper());
    }

    @SuppressWarnings("unchecked")
    private static <T> RowMapper<T> anyRowMapper() {
        return any(RowMapper.class);
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static <T> ArgumentCaptor<RowMapper<T>> rowMapperCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(RowMapper.class);
    }
}
