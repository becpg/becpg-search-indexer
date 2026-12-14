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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

class NodeAssociationReaderTest {

    private final NamedParameterJdbcOperations jdbc = mock(NamedParameterJdbcOperations.class);
    private final NodeAssociationReader reader = new NodeAssociationReader(jdbc,
            new NodeAssociationQuery("workspace://SpacesStore", 2));

    @Test
    void runsOneQueryPerPartition() {
        when(jdbc.query(anyString(), any(SqlParameterSource.class), anyRowMapper())).thenReturn(List.of());

        reader.read(List.of(1L, 2L, 3L));

        verify(jdbc, times(2)).query(anyString(), any(SqlParameterSource.class), anyRowMapper());
    }

    @Test
    void runsNoQueryWithoutId() {
        assertThat(reader.read(List.of())).isEmpty();

        verify(jdbc, never()).query(anyString(), any(SqlParameterSource.class), anyRowMapper());
    }

    @Test
    void mapsEachColumnOfTheRow() throws SQLException {
        ArgumentCaptor<RowMapper<NodeAssociation>> mapper = rowMapperCaptor();
        when(jdbc.query(anyString(), any(MapSqlParameterSource.class), mapper.capture())).thenReturn(List.of());
        reader.read(List.of(1L));

        NodeAssociation association = mapper.getValue().mapRow(row(), 0);

        assertThat(association).isEqualTo(new NodeAssociation(7L, "http://uri", "suppliers", "workspace", "SpacesStore", "u1"));
    }

    private static ResultSet row() throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.getLong(1)).thenReturn(7L);
        when(resultSet.getString(2)).thenReturn("http://uri");
        when(resultSet.getString(3)).thenReturn("suppliers");
        when(resultSet.getString(4)).thenReturn("workspace");
        when(resultSet.getString(5)).thenReturn("SpacesStore");
        when(resultSet.getString(6)).thenReturn("u1");
        return resultSet;
    }

    @SuppressWarnings("unchecked")
    private static RowMapper<NodeAssociation> anyRowMapper() {
        return any(RowMapper.class);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ArgumentCaptor<RowMapper<NodeAssociation>> rowMapperCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(RowMapper.class);
    }
}
