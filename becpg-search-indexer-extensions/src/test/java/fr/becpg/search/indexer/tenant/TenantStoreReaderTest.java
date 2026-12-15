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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

class TenantStoreReaderTest {

    private final NamedParameterJdbcOperations jdbc = mock(NamedParameterJdbcOperations.class);
    private final JdbcOperations plainJdbc = mock(JdbcOperations.class);

    @Test
    void detectsTenantStores() {
        when(jdbc.getJdbcOperations()).thenReturn(plainJdbc);
        when(plainJdbc.queryForObject(TenantStoreReader.COUNT_TENANT_STORES, Long.class)).thenReturn(2L, 0L);
        TenantStoreReader reader = new TenantStoreReader(jdbc, 10);

        assertThat(reader.hasTenantStores()).isTrue();
        assertThat(reader.hasTenantStores()).isFalse();
    }

    @Test
    void queriesTheStoresByBatch() {
        TenantStoreReader reader = new TenantStoreReader(jdbc, 2);

        reader.storeIdentifiersOf(List.of(1L, 2L, 3L));

        verify(jdbc, times(2)).query(eq(TenantStoreReader.STORES_OF_NODES), any(SqlParameterSource.class),
                any(RowCallbackHandler.class));
    }
}
