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

import static fr.becpg.search.indexer.tenant.TenantTestEvents.event;
import static fr.becpg.search.indexer.tenant.TenantTestEvents.propertiesOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.alfresco.reindexing.model.ReindexingEvent;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.batch.infrastructure.item.Chunk;

class TenantTaggingItemWriterTest {

    private final List<ReindexingEvent> written = new ArrayList<>();
    private final TenantResolver resolver = mock(TenantResolver.class);
    private final TenantMappingRegistrar registrar = mock(TenantMappingRegistrar.class);
    private final TenantTaggingItemWriter writer = new TenantTaggingItemWriter(chunk -> written.addAll(chunk.getItems()),
            resolver, registrar);

    @Test
    void passesTheChunkUnchangedWithoutTenantNode() throws Exception {
        ReindexingEvent event = event(1L);
        when(resolver.tenantsOf(anyCollection())).thenReturn(Map.of());

        writer.write(new Chunk<>(List.of(event)));

        assertThat(written).containsExactly(event);
    }

    @Test
    void marksTheTenantNodesOnly() throws Exception {
        when(resolver.tenantsOf(anyCollection())).thenReturn(Map.of(2L, "acme"));

        writer.write(new Chunk<>(List.of(event(1L), event(2L))));

        assertThat(propertiesOf(written.get(0))).doesNotContainKey(TenantMarker.PROPERTY);
        assertThat(propertiesOf(written.get(1))).containsEntry(TenantMarker.PROPERTY, "acme");
    }

    @Test
    void mapsTheFieldBeforeWriting() throws Exception {
        when(resolver.tenantsOf(anyCollection())).thenReturn(Map.of());

        writer.write(new Chunk<>(List.of(event(1L))));

        InOrder order = inOrder(registrar, resolver);
        order.verify(registrar).ensureMapped();
        order.verify(resolver).tenantsOf(Set.of(1L));
    }
}
