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
package fr.becpg.search.indexer.namespace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class RepositoryNamespaceCatalogTest {

    private static final String BECPG = "{http://www.bcpg.fr/model/becpg/1.0}bcpgmodel";

    private final RepositoryModelClient client = mock(RepositoryModelClient.class);
    private final RepositoryNamespaceCatalog catalog = new RepositoryNamespaceCatalog(client);

    @Test
    void readsTheNewModels() throws IOException {
        when(client.modelsDiff(Map.of())).thenReturn(List.of(new ModelDiff(BECPG, "NEW", 42L)));
        when(client.modelXml(BECPG)).thenReturn(ModelNamespaceParserTest.BECPG_MODEL);

        assertThat(catalog.refresh()).isTrue();

        assertThat(catalog.prefixesByUri()).containsEntry("http://www.bcpg.fr/model/becpg/1.0", "bcpg").hasSize(2);
        assertThat(catalog.modelCount()).isEqualTo(1);
    }

    @Test
    void sendsTheKnownChecksumsAndReadsNothingWhenUnchanged() throws IOException {
        when(client.modelsDiff(Map.of())).thenReturn(List.of(new ModelDiff(BECPG, "NEW", 42L)));
        when(client.modelXml(BECPG)).thenReturn(ModelNamespaceParserTest.BECPG_MODEL);
        catalog.refresh();
        when(client.modelsDiff(Map.of(BECPG, 42L))).thenReturn(List.of(new ModelDiff(BECPG, "UNCHANGED", 42L)));

        assertThat(catalog.refresh()).isFalse();
        verify(client).modelsDiff(Map.of(BECPG, 42L));
    }

    @Test
    void forgetsTheRemovedModels() throws IOException {
        when(client.modelsDiff(Map.of())).thenReturn(List.of(new ModelDiff(BECPG, "NEW", 42L)));
        when(client.modelXml(BECPG)).thenReturn(ModelNamespaceParserTest.BECPG_MODEL);
        catalog.refresh();
        when(client.modelsDiff(Map.of(BECPG, 42L))).thenReturn(List.of(new ModelDiff(BECPG, "REMOVED", null)));

        assertThat(catalog.refresh()).isTrue();
        assertThat(catalog.prefixesByUri()).isEmpty();
    }

    @Test
    void ignoresARemovalOfAnUnknownModel() throws IOException {
        when(client.modelsDiff(Map.of())).thenReturn(List.of(new ModelDiff(BECPG, "REMOVED", null)));

        assertThat(catalog.refresh()).isFalse();
        verify(client, never()).modelXml(BECPG);
    }
}
