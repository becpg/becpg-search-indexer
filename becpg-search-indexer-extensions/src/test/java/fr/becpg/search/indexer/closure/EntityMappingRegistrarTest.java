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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch._types.mapping.Property;

class EntityMappingRegistrarTest {

    private static final String INDEX = "alfresco";
    private static final Map<String, Property> PROPERTIES = Map.of("becpg_collections",
            Property.of(property -> property.keyword(keyword -> keyword)));

    private final EntityDocumentGateway gateway = mock(EntityDocumentGateway.class);
    private final EntityMappingRegistrar.IndexIdentityReader identity = mock(EntityMappingRegistrar.IndexIdentityReader.class);
    private final AtomicLong clock = new AtomicLong(1_000);
    private final EntityMappingRegistrar registrar = new EntityMappingRegistrar(gateway, identity, PROPERTIES,
            new EntityMappingRegistrar.RegistrarSettings(100, clock::get));

    @Test
    void mapsOncePerIndexIdentity() throws IOException {
        when(identity.read(INDEX)).thenReturn("alfresco@1");

        assertThat(registrar.ensureMapping(INDEX)).isTrue();
        clock.addAndGet(500);
        assertThat(registrar.ensureMapping(INDEX)).isTrue();

        verify(gateway, times(1)).putMapping(INDEX, PROPERTIES);
    }

    @Test
    void mapsAgainARecreatedIndex() throws IOException {
        when(identity.read(INDEX)).thenReturn("alfresco@1", "alfresco@2");

        registrar.ensureMapping(INDEX);
        clock.addAndGet(500);
        registrar.ensureMapping(INDEX);

        verify(gateway, times(2)).putMapping(INDEX, PROPERTIES);
    }

    @Test
    void doesNotCheckTheIdentityWithinTheInterval() throws IOException {
        when(identity.read(INDEX)).thenReturn("alfresco@1");

        registrar.ensureMapping(INDEX);
        registrar.ensureMapping(INDEX);

        verify(identity, times(1)).read(INDEX);
    }

    @Test
    void refusedMappingSwitchesTheEnrichmentOff() throws IOException {
        when(identity.read(INDEX)).thenReturn("alfresco@1");
        doThrow(new EntityMappingRejectedException("refused", null)).when(gateway).putMapping(eq(INDEX), anyMap());

        assertThat(registrar.ensureMapping(INDEX)).isFalse();
        clock.addAndGet(500);
        assertThat(registrar.ensureMapping(INDEX)).isFalse();

        verify(gateway, times(1)).putMapping(eq(INDEX), anyMap());
    }

    @Test
    void transientFailureFailsTheChunk() throws IOException {
        when(identity.read(INDEX)).thenReturn("alfresco@1");
        doThrow(new IOException("timeout")).when(gateway).putMapping(eq(INDEX), anyMap());

        assertThrows(UncheckedIOException.class, () -> registrar.ensureMapping(INDEX));
    }

    @Test
    void raisesTheNestedFieldLimitBeforeMappingTheNestedLists() throws IOException {
        Map<String, Property> nested = Map.of("dl_ingList", Property.of(property -> property.nested(n -> n)), "dl_nutList",
                Property.of(property -> property.nested(n -> n)), "becpg_collections", Property.of(property -> property.keyword(k -> k)));
        when(identity.read(INDEX)).thenReturn("alfresco@1");

        new EntityMappingRegistrar(gateway, identity, nested, new EntityMappingRegistrar.RegistrarSettings(100, clock::get))
                .ensureMapping(INDEX);

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(gateway);
        order.verify(gateway).ensureNestedFieldsLimit(INDEX, 2);
        order.verify(gateway).putMapping(INDEX, nested);
    }
}
