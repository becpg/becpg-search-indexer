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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import fr.becpg.search.indexer.closure.ClosureFields;
import fr.becpg.search.indexer.closure.EntityNode;

class DatalistLineReaderTest {

    private final NamedParameterJdbcOperations jdbc = mock(NamedParameterJdbcOperations.class);
    private final DatalistModel model = new DatalistModelParser().parse(List.of("bcpg:nutList bcpg:nutListNut assoc",
            "bcpg:nutList bcpg:nutListValue double"));
    private final QNameIds ids = new QNameIds(Map.of(ClosureFields.ENTITY_LISTS, 5L, "bcpg:nutList", 1L));

    @Test
    void readsLinesValuesAndAssociationsPerPartition() {
        when(jdbc.query(any(String.class), any(SqlParameterSource.class), anyRowMapper())).thenReturn(List.of());

        reader(model).read(List.of(1L, 2L, 3L), ids);

        verify(jdbc, times(2)).query(eq(DatalistLineQuery.LINES_SQL), any(SqlParameterSource.class), anyRowMapper());
        verify(jdbc, times(2)).query(eq(DatalistLineQuery.LINE_PROPERTIES_SQL), any(SqlParameterSource.class), anyRowMapper());
        verify(jdbc, times(2)).query(eq(DatalistLineQuery.LINE_ASSOCIATIONS_SQL), any(SqlParameterSource.class), anyRowMapper());
    }

    @Test
    void emptyModelReadsNothing() {
        assertThat(reader(DatalistModel.empty()).read(List.of(1L), ids)).isEmpty();

        verify(jdbc, never()).query(any(String.class), any(SqlParameterSource.class), anyRowMapper());
    }

    @Test
    void findsEachEntityOnce() {
        when(jdbc.query(eq(DatalistLineQuery.ENTITIES_SQL), any(SqlParameterSource.class), anyRowMapper()))
                .thenReturn(List.of(new EntityNode(7L, "u7")), List.of(new EntityNode(7L, "u7"), new EntityNode(8L, "u8")));

        assertThat(reader(model).entitiesOf(List.of(1L, 2L, 3L), ids)).containsExactly(new EntityNode(7L, "u7"),
                new EntityNode(8L, "u8"));
    }

    @Test
    void requiredNamesCoverTypesFieldsAndTheListFolder() {
        assertThat(reader(model).requiredNames()).contains("bcpg:nutList", "bcpg:nutListNut", "bcpg:nutListValue",
                ClosureFields.ENTITY_LISTS);
    }

    @Test
    void readsTheStoredValueOfEachPersistedType() throws SQLException {
        assertThat(DatalistLineReader.storedValue(row(DatalistLineReader.PERSISTED_BOOLEAN))).isEqualTo(true);
        assertThat(DatalistLineReader.storedValue(row(DatalistLineReader.PERSISTED_LONG))).isEqualTo(4L);
        assertThat(DatalistLineReader.storedValue(row(DatalistLineReader.PERSISTED_FLOAT))).isEqualTo(1.5f);
        assertThat(DatalistLineReader.storedValue(row(DatalistLineReader.PERSISTED_DOUBLE))).isEqualTo(2.5d);
        assertThat(DatalistLineReader.storedValue(row(DatalistLineReader.PERSISTED_STRING))).isEqualTo("text");
        assertThat(DatalistLineReader.storedValue(row(9))).isNull();
    }

    @Test
    void mapsAnAssociationRowToANodeReference() throws SQLException {
        ArgumentCaptor<RowMapper<LineValue>> mapper = rowMapperCaptor();
        when(jdbc.query(any(String.class), any(SqlParameterSource.class), anyRowMapper())).thenReturn(List.of());
        when(jdbc.query(eq(DatalistLineQuery.LINE_ASSOCIATIONS_SQL), any(SqlParameterSource.class), mapper.capture()))
                .thenReturn(List.of());
        reader(model).read(List.of(1L), ids);
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.getLong(1)).thenReturn(100L);
        when(resultSet.getLong(2)).thenReturn(20L);
        when(resultSet.getString(3)).thenReturn("workspace");
        when(resultSet.getString(4)).thenReturn("SpacesStore");
        when(resultSet.getString(5)).thenReturn("u1");

        assertThat(mapper.getValue().mapRow(resultSet, 0)).isEqualTo(new LineValue(100L, 20L, "workspace://SpacesStore/u1"));
    }

    @Test
    void mapsALineRowWithItsNodeReference() throws SQLException {
        ArgumentCaptor<RowMapper<LineRow>> mapper = rowMapperCaptor();
        when(jdbc.query(any(String.class), any(SqlParameterSource.class), anyRowMapper())).thenReturn(List.of());
        when(jdbc.query(eq(DatalistLineQuery.LINES_SQL), any(SqlParameterSource.class), mapper.capture())).thenReturn(List.of());
        reader(model).read(List.of(1L), ids);
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.getLong(1)).thenReturn(7L);
        when(resultSet.getLong(2)).thenReturn(100L);
        when(resultSet.getLong(3)).thenReturn(1L);
        when(resultSet.getString(4)).thenReturn("l1");

        assertThat(mapper.getValue().mapRow(resultSet, 0)).isEqualTo(new LineRow(7L, 100L, 1L, "workspace://SpacesStore/l1"));
    }

    @Test
    void archivedEntitiesAreReadFromTheArchiveStore() {
        ArgumentCaptor<SqlParameterSource> parameters = ArgumentCaptor.forClass(SqlParameterSource.class);
        when(jdbc.query(eq(DatalistLineQuery.ENTITIES_SQL), parameters.capture(), anyRowMapper()))
                .thenReturn(List.of(new EntityNode(7L, "u7")));

        assertThat(reader(model).archivedEntitiesOf(List.of(1L), ids)).containsExactly(new EntityNode(7L, "u7"));
        assertThat(parameters.getValue().getValue(DatalistLineQuery.PARAM_PROTOCOL)).isEqualTo("archive");
    }

    @Test
    void readsTheNodeIdsOfUuidsPerPartition() {
        when(jdbc.query(eq(DatalistLineQuery.NODES_BY_UUID_SQL), any(SqlParameterSource.class), anyRowMapper()))
                .thenReturn(List.of(new EntityNode(7L, "u7"), new EntityNode(8L, "u8")), List.of(new EntityNode(9L, "u9")));

        assertThat(reader(model).nodeIdsByUuid(List.of("u7", "u8", "u9"))).containsExactly(7L, 8L, 9L);
    }

    private DatalistLineReader reader(DatalistModel datalistModel) {
        return new DatalistLineReader(jdbc, new DatalistLineQuery("workspace://SpacesStore", 2), datalistModel,
                new NestedLineAssembler(datalistModel, 100));
    }

    private static ResultSet row(int persistedType) throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.getInt(3)).thenReturn(persistedType);
        when(resultSet.getBoolean(4)).thenReturn(true);
        when(resultSet.getLong(5)).thenReturn(4L);
        when(resultSet.getFloat(6)).thenReturn(1.5f);
        when(resultSet.getDouble(7)).thenReturn(2.5d);
        when(resultSet.getString(8)).thenReturn("text");
        return resultSet;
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
