/*-
 * #%L
 * beCPG Search Indexer :: Extensions
 * %%
 * Copyright (C) 2026 beCPG
 * %%
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Lesser Public License for more details.
 * 
 * You should have received a copy of the GNU General Lesser Public
 * License along with this program.  If not, see
 * <http://www.gnu.org/licenses/lgpl-3.0.html>.
 * #L%
 */
package fr.becpg.search.indexer.tenant;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.io.UncheckedIOException;

import org.junit.jupiter.api.Test;

class TenantMappingRegistrarTest {

    private final TenantMappingGateway gateway = mock(TenantMappingGateway.class);
    private final TenantMappingRegistrar registrar = new TenantMappingRegistrar(gateway, () -> "becpg");

    @Test
    void mapsTheFieldOncePerIndex() throws IOException {
        registrar.ensureMapped();
        registrar.ensureMapped();

        verify(gateway, times(1)).putKeywordField("becpg", TenantDomain.FIELD);
    }

    @Test
    void doesNotRetryARefusal() throws IOException {
        doThrow(new TenantMappingGateway.MappingRejectedException("refused", null)).when(gateway)
                .putKeywordField("becpg", TenantDomain.FIELD);

        registrar.ensureMapped();
        registrar.ensureMapped();

        verify(gateway, times(1)).putKeywordField("becpg", TenantDomain.FIELD);
    }

    @Test
    void failsTheChunkAndRetriesOnATransientFailure() throws IOException {
        doThrow(new IOException("down")).when(gateway).putKeywordField("becpg", TenantDomain.FIELD);

        assertThatThrownBy(registrar::ensureMapped).isInstanceOf(UncheckedIOException.class);
        assertThatThrownBy(registrar::ensureMapped).isInstanceOf(UncheckedIOException.class);
        verify(gateway, times(2)).putKeywordField("becpg", TenantDomain.FIELD);
    }
}
