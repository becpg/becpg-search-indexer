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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AssociationMappingRegistrarTest {

    private static final String INDEX = "alfresco";
    private static final String SUPPLIERS = "bcpg:suppliers";
    private static final String CLIENTS = "bcpg:clients";

    private static final String IDENTITY = "alfresco@uuid-1";
    private static final long CHECK_INTERVAL = 1000;

    private AssociationIndexGateway gateway;
    private long now;

    @BeforeEach
    void setUp() throws IOException {
        gateway = mock(AssociationIndexGateway.class);
        when(gateway.readMapping(INDEX)).thenReturn(new IndexMappingSnapshot(Set.of("bcpg%3Aclients"), Set.of(CLIENTS), 10));
        when(gateway.readTotalFieldsLimit(INDEX)).thenReturn(7500L);
        when(gateway.readIndexIdentity(INDEX)).thenReturn(IDENTITY);
        now = 0;
    }

    @Test
    void fieldAlreadyMappedIsNotPutAgain() throws IOException {
        Set<String> accepted = registrar(0, 0).ensureFields(List.of(CLIENTS));

        assertThat(accepted).containsExactly(CLIENTS);
        verify(gateway, never()).putAssociationField(anyString(), anyString());
    }

    @Test
    void newFieldIsPutOnceAndCached() throws IOException {
        AssociationMappingRegistrar registrar = registrar(0, 0);

        registrar.ensureFields(List.of(SUPPLIERS));
        Set<String> accepted = registrar.ensureFields(List.of(SUPPLIERS));

        assertThat(accepted).containsExactly(SUPPLIERS);
        verify(gateway, times(1)).putAssociationField(INDEX, SUPPLIERS);
        verify(gateway, times(1)).readMapping(INDEX);
    }

    @Test
    void newFieldIsListedAsRegisteredAssociation() {
        AssociationMappingRegistrar registrar = registrar(0, 0);

        registrar.ensureFields(List.of(SUPPLIERS));

        assertThat(registrar.registeredAssociations()).containsExactlyInAnyOrder(CLIENTS, SUPPLIERS);
    }

    @Test
    void fieldIsSkippedWhenTheLimitMinusHeadroomIsReached() throws IOException {
        Set<String> accepted = registrar(15, 5).ensureFields(List.of(SUPPLIERS));

        assertThat(accepted).isEmpty();
        verify(gateway, never()).putAssociationField(anyString(), anyString());
    }

    @Test
    void fieldFitsJustUnderTheLimitMinusHeadroom() throws IOException {
        Set<String> accepted = registrar(16, 5).ensureFields(List.of(SUPPLIERS));

        assertThat(accepted).containsExactly(SUPPLIERS);
    }

    @Test
    void refusedFieldIsSkippedAndNotRetried() throws IOException {
        doThrow(new AssociationMappingRejectedException("refused", null)).when(gateway).putAssociationField(INDEX, SUPPLIERS);
        AssociationMappingRegistrar registrar = registrar(0, 0);

        registrar.ensureFields(List.of(SUPPLIERS));
        Set<String> accepted = registrar.ensureFields(List.of(SUPPLIERS));

        assertThat(accepted).isEmpty();
        verify(gateway, times(1)).putAssociationField(INDEX, SUPPLIERS);
    }

    @Test
    void unreachableClusterFailsTheChunk() throws IOException {
        doThrow(new IOException("down")).when(gateway).putAssociationField(INDEX, SUPPLIERS);

        assertThrows(UncheckedIOException.class, () -> registrar(0, 0).ensureFields(List.of(SUPPLIERS)));
    }

    @Test
    void unknownLimitNeverFallsUnderTheFieldsAlreadyMapped() throws IOException {
        when(gateway.readTotalFieldsLimit(INDEX)).thenReturn(0L);
        when(gateway.readMapping(INDEX)).thenReturn(new IndexMappingSnapshot(Set.of(), Set.of(), 2577));

        assertThat(registrar(0, 100).ensureFields(List.of(SUPPLIERS))).containsExactly(SUPPLIERS);
    }

    @Test
    void fallbackLimitIsTheDefaultForSmallMappings() {
        assertThat(AssociationMappingRegistrar.fallbackLimit(0, 10)).isEqualTo(AssociationMappingRegistrar.DEFAULT_TOTAL_FIELDS_LIMIT);
        assertThat(AssociationMappingRegistrar.fallbackLimit(7500, 10)).isEqualTo(7500);
    }

    @Test
    void recreatedIndexIsMappedAgain() throws IOException {
        AssociationMappingRegistrar registrar = registrar(0, 0);
        registrar.ensureFields(List.of(SUPPLIERS));
        when(gateway.readIndexIdentity(INDEX)).thenReturn("alfresco@uuid-2");
        when(gateway.readMapping(INDEX)).thenReturn(new IndexMappingSnapshot(Set.of(), Set.of(), 10));

        now = CHECK_INTERVAL;
        Set<String> accepted = registrar.ensureFields(List.of(SUPPLIERS));

        assertThat(accepted).containsExactly(SUPPLIERS);
        verify(gateway, times(2)).putAssociationField(INDEX, SUPPLIERS);
    }

    @Test
    void identityIsNotCheckedBeforeTheInterval() throws IOException {
        AssociationMappingRegistrar registrar = registrar(0, 0);
        registrar.ensureFields(List.of(CLIENTS));

        now = CHECK_INTERVAL - 1;
        registrar.ensureFields(List.of(CLIENTS));

        verify(gateway, times(1)).readIndexIdentity(INDEX);
    }

    @Test
    void unchangedIndexKeepsItsCachedMapping() throws IOException {
        AssociationMappingRegistrar registrar = registrar(0, 0);
        registrar.ensureFields(List.of(CLIENTS));

        now = CHECK_INTERVAL;
        registrar.ensureFields(List.of(CLIENTS));

        verify(gateway, times(1)).readMapping(INDEX);
        verify(gateway, times(2)).readIndexIdentity(INDEX);
    }

    @Test
    void configuredLimitWinsOverTheSettings() throws IOException {
        registrar(100, 0).ensureFields(List.of(SUPPLIERS));

        verify(gateway, never()).readTotalFieldsLimit(INDEX);
    }

    @Test
    void emptyRequestReadsNothing() throws IOException {
        assertThat(registrar(0, 0).ensureFields(List.of())).isEmpty();

        verify(gateway, never()).readMapping(anyString());
    }

    @Test
    void resetReadsTheMappingAgain() throws IOException {
        AssociationMappingRegistrar registrar = registrar(0, 0);
        registrar.ensureFields(List.of(CLIENTS));

        registrar.reset();
        registrar.ensureFields(List.of(CLIENTS));

        verify(gateway, times(2)).readMapping(INDEX);
    }

    @Test
    void encodesLikeTheUpstreamPropertyFields() {
        assertThat(AssociationMappingRegistrar.encode("bcpg:suppliers")).isEqualTo("bcpg%3Asuppliers");
    }

    private AssociationMappingRegistrar registrar(long configuredLimit, int headroom) {
        return new AssociationMappingRegistrar(gateway, () -> INDEX,
                new AssociationMappingRegistrar.RegistrarSettings(configuredLimit, headroom, CHECK_INTERVAL), () -> now);
    }
}
