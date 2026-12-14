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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StaleAssociationCleanerTest {

    private static final String INDEX = "alfresco";
    private static final String DOC_A = "workspace://SpacesStore/a";
    private static final String DOC_B = "workspace://SpacesStore/b";
    private static final long START_TIME = 1_700_000_000_000L;

    private AssociationIndexGateway gateway;
    private AssociationMappingRegistrar registrar;
    private StaleAssociationCleaner cleaner;

    @BeforeEach
    void setUp() {
        gateway = mock(AssociationIndexGateway.class);
        registrar = mock(AssociationMappingRegistrar.class);
        when(registrar.registeredAssociations()).thenReturn(Set.of("bcpg:suppliers", "bcpg:clients"));
        cleaner = new StaleAssociationCleaner(gateway, () -> INDEX, registrar);
    }

    @Test
    void staleFieldsAreRegisteredAssociationsNoLongerPresent() {
        Set<String> stale = StaleAssociationCleaner.staleFieldsOf(Set.of("cm:name", "bcpg:suppliers", "bcpg:clients"),
                Set.of("bcpg:suppliers", "bcpg:clients"), Set.of("bcpg:clients"));

        assertThat(stale).containsExactly("bcpg%3Asuppliers");
    }

    @Test
    void findsStaleFieldsOfExistingDocuments() throws IOException {
        when(gateway.readPropertyNames(any(), any())).thenReturn(Map.of(
                DOC_A, Set.of("cm:name", "bcpg:suppliers"),
                DOC_B, Set.of("bcpg:clients")));

        Map<String, Set<String>> stale = cleaner.findStaleFields(Map.of(DOC_A, Set.of(), DOC_B, Set.of("bcpg:clients")));

        assertThat(stale).containsExactly(Map.entry(DOC_A, Set.of("bcpg%3Asuppliers")));
    }

    @Test
    void readsNothingWhenNoAssociationFieldWasEverMapped() throws IOException {
        when(registrar.registeredAssociations()).thenReturn(Set.of());

        assertThat(cleaner.findStaleFields(Map.of(DOC_A, Set.of()))).isEmpty();
        verify(gateway, never()).readPropertyNames(anyString(), any());
    }

    @Test
    void removesNothingWhenNothingIsStale() throws IOException {
        cleaner.removeStaleFields(Map.of(), START_TIME);

        verify(gateway, never()).removeFields(anyString(), anyMap(), anyLong());
    }

    @Test
    void removesStaleFieldsFromTheCurrentIndex() throws IOException {
        Map<String, Set<String>> stale = Map.of(DOC_A, Set.of("bcpg%3Asuppliers"));

        cleaner.removeStaleFields(stale, START_TIME);

        verify(gateway).removeFields(INDEX, stale, START_TIME);
    }

    @Test
    void failedPreviousNamesReadFailsTheChunk() throws IOException {
        when(gateway.readPropertyNames(any(), any())).thenThrow(new IOException("shard unavailable"));

        assertThrows(UncheckedIOException.class, () -> cleaner.findStaleFields(Map.of(DOC_A, Set.of())));
    }

    @Test
    void unreachableClusterFailsTheChunk() throws IOException {
        doThrow(new IOException("down")).when(gateway).removeFields(anyString(), anyMap(), anyLong());

        assertThrows(UncheckedIOException.class,
                () -> cleaner.removeStaleFields(Map.of(DOC_A, Set.of("bcpg%3Asuppliers")), START_TIME));
    }
}
