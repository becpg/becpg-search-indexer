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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.ConnectException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class NamespacePrefixRefresherTest {

    private static final Map<String, String> FILE = Map.of("http://www.alfresco.org/model/content/1.0", "cm",
            "http://www.bcpg.fr/model/becpg/1.0", "old");

    private final RepositoryNamespaceCatalog catalog = mock(RepositoryNamespaceCatalog.class);
    private final List<Map<String, String>> published = new ArrayList<>();
    private final NamespacePrefixRefresher refresher = new NamespacePrefixRefresher(catalog, FILE, published::add,
            new NamespacePrefixRefresher.RefreshSchedule("http://repo", Duration.ofMinutes(10), Duration.ofMinutes(1)));

    @AfterEach
    void stop() {
        refresher.destroy();
    }

    @Test
    void mergesTheRepositoryPrefixesOntoTheFile() throws IOException {
        when(catalog.refresh()).thenReturn(true);
        when(catalog.prefixesByUri()).thenReturn(Map.of("http://www.bcpg.fr/model/becpg/1.0", "bcpg",
                "http://client/model", "client"));

        assertThat(refresher.refreshNow()).isTrue();

        assertThat(published).singleElement().isEqualTo(Map.of("http://www.alfresco.org/model/content/1.0", "cm",
                "http://www.bcpg.fr/model/becpg/1.0", "bcpg", "http://client/model", "client"));
    }

    @Test
    void keepsTheFileWhenTheRepositoryDoesNotAnswer() throws IOException {
        when(catalog.refresh()).thenThrow(new ConnectException("refused"));

        assertThat(refresher.refreshNow()).isFalse();
        assertThat(published).isEmpty();
    }

    @Test
    void publishesOnlyWhenAModelChanged() throws IOException {
        when(catalog.refresh()).thenReturn(false);
        when(catalog.prefixesByUri()).thenReturn(Map.of());

        refresher.refreshNow();
        refresher.refreshNow();

        assertThat(published).hasSize(1);
    }

    @Test
    void readsTheRepositoryAtStartUp() throws IOException {
        when(catalog.refresh()).thenReturn(true);
        when(catalog.prefixesByUri()).thenReturn(Map.of());

        refresher.afterSingletonsInstantiated();

        assertThat(published).hasSize(1);
    }

    @Test
    void readsTheModelsAgainForANamespaceMetBeforeTheNextRefresh() throws IOException {
        when(catalog.refresh()).thenReturn(true);
        when(catalog.prefixesByUri()).thenReturn(Map.of("http://client/model", "cli"));

        assertThat(refresher.resolveUnknown("http://client/model")).isEqualTo("cli");
        assertThat(published).singleElement().satisfies(map -> assertThat(map).containsEntry("http://client/model", "cli"));
    }

    @Test
    void doesNotAskAgainForANamespaceNoModelDeclares() throws IOException {
        long[] now = { 0 };
        NamespacePrefixRefresher timed = new NamespacePrefixRefresher(catalog, FILE, published::add,
                new NamespacePrefixRefresher.RefreshSchedule("http://repo", Duration.ofMinutes(10), Duration.ofMinutes(1)), () -> now[0]);
        when(catalog.refresh()).thenReturn(false);
        when(catalog.prefixesByUri()).thenReturn(Map.of());

        assertThat(timed.resolveUnknown("http://nowhere")).isNull();
        assertThat(timed.resolveUnknown("http://nowhere")).isNull();
        verify(catalog, times(1)).refresh();

        now[0] = NamespacePrefixRefresher.UNKNOWN_NAMESPACE_RETRY.toMillis();
        timed.resolveUnknown("http://nowhere");
        verify(catalog, times(2)).refresh();
        timed.destroy();
    }
}
