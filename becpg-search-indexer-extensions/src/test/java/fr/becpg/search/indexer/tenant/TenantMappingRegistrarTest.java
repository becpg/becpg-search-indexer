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
