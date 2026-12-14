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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.alfresco.reindexing.config.PrefixNamespaceConfig;

class AssociationValueAssemblerTest {

    private static final String BCPG_URI = "http://www.bcpg.fr/model/becpg/1.0";
    private static final String UNKNOWN_URI = "http://example.org/unknown/1.0";
    private static final String WORKSPACE = "workspace";
    private static final String SPACES_STORE = "SpacesStore";

    private PrefixNamespaceConfig prefixNamespaceConfig;

    @BeforeEach
    void setUp() {
        prefixNamespaceConfig = mock(PrefixNamespaceConfig.class);
        Map<String, String> prefixes = Map.of(BCPG_URI, "bcpg");
        when(prefixNamespaceConfig.prefixUriMapper()).thenReturn(prefixes::get);
    }

    @Test
    void groupsTargetsByNodeAndAssociationInRowOrder() {
        AssociationValueAssembler assembler = new AssociationValueAssembler(prefixNamespaceConfig, AssociationValueFormat.NODEREF, List.of());

        Map<Long, Map<String, List<String>>> values = assembler.assemble(List.of(
                association(1L, BCPG_URI, "suppliers", "u1"),
                association(1L, BCPG_URI, "suppliers", "u2"),
                association(1L, BCPG_URI, "clients", "u3"),
                association(2L, BCPG_URI, "suppliers", "u4")));

        assertThat(values.get(1L)).containsExactly(
                Map.entry("bcpg:suppliers", List.of("workspace://SpacesStore/u1", "workspace://SpacesStore/u2")),
                Map.entry("bcpg:clients", List.of("workspace://SpacesStore/u3")));
        assertThat(values.get(2L)).containsExactly(Map.entry("bcpg:suppliers", List.of("workspace://SpacesStore/u4")));
    }

    @Test
    void skipsAssociationsWhoseNamespaceHasNoPrefix() {
        AssociationValueAssembler assembler = new AssociationValueAssembler(prefixNamespaceConfig, AssociationValueFormat.NODEREF, List.of());

        Map<Long, Map<String, List<String>>> values = assembler.assemble(List.of(association(1L, UNKNOWN_URI, "links", "u1")));

        assertThat(values).isEmpty();
    }

    @Test
    void skipsExcludedNames() {
        AssociationValueAssembler assembler = new AssociationValueAssembler(prefixNamespaceConfig, AssociationValueFormat.NODEREF,
                List.of("bcpg:clients"));

        Map<Long, Map<String, List<String>>> values = assembler.assemble(List.of(
                association(1L, BCPG_URI, "clients", "u1"),
                association(1L, BCPG_URI, "suppliers", "u2")));

        assertThat(values.get(1L)).containsOnlyKeys("bcpg:suppliers");
    }

    @Test
    void writesBareUuidsWhenConfigured() {
        AssociationValueAssembler assembler = new AssociationValueAssembler(prefixNamespaceConfig, AssociationValueFormat.UUID, null);

        Map<Long, Map<String, List<String>>> values = assembler.assemble(List.of(association(1L, BCPG_URI, "suppliers", "u1")));

        assertThat(values.get(1L).get("bcpg:suppliers")).containsExactly("u1");
    }

    private static NodeAssociation association(long sourceId, String uri, String localName, String targetUuid) {
        return new NodeAssociation(sourceId, uri, localName, WORKSPACE, SPACES_STORE, targetUuid);
    }
}
