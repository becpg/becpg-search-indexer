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
package fr.becpg.search.indexer.multiinstance;

import static fr.becpg.search.indexer.multiinstance.InstanceTestDefinitions.definition;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class InstancePropertyOverlayTest {

    @Test
    void bindsTheUpstreamGraphToTheInstance() {
        Map<String, Object> overlay = InstancePropertyOverlay.of(definition("client-a"));

        assertThat(overlay).containsEntry("spring.datasource.url", "jdbc:mysql://db-client-a/alfresco")
                .containsEntry("spring.datasource.password", "pw")
                .containsEntry("elasticsearch.indexName", "becpg-client-a")
                .containsEntry("alfresco.reindex.continuous.watermarkIndexName", "becpg-indexer-state-client-a")
                .containsEntry("alfresco.reindex.dead-letter.indexName", "becpg-indexer-dlq-client-a")
                .containsEntry("alfresco.repository.url", "http://client-a:8080/alfresco")
                .containsEntry("alfresco.content.transform.sharedSecret", "secret-client-a")
                .containsEntry("spring.batch.datasource.url", "jdbc:hsqldb:mem:batch-client-a")
                .containsEntry("spring.datasource.hikari.maximum-pool-size", "3")
                .containsEntry("becpg.admin.instance-id", "client-a")
                .containsEntry(InstancePropertyOverlay.INSTANCE_ID, "client-a")
                .containsEntry("spring.jmx.enabled", "false");
    }

    @Test
    void keepsTheProcessWideSecretWhenTheEntryHasNone() {
        InstanceDefinition definition = InstanceDefinition.of("inst1",
                new InstanceDefinition.DatabaseAccess("jdbc:mysql://db/alfresco", "alfresco", ""),
                new InstanceDefinition.RepositoryAccess("http://inst1", ""),
                new InstanceDefinition.InstanceIndices("a", "b", "c"), Map.of());

        assertThat(InstancePropertyOverlay.of(definition)).doesNotContainKey("alfresco.content.transform.sharedSecret");
    }

    @Test
    void letsAnOverrideReplaceTheOverlayKeyWhateverItsSpelling() {
        Map<String, Object> overlay = InstancePropertyOverlay.of(
                definition("inst1", "pw", Map.of("alfresco.reindex.pageSize", "100")));

        assertThat(overlay).containsEntry("alfresco.reindex.pageSize", "100").doesNotContainKey("alfresco.reindex.pagesize");
    }

    @Test
    void sizesThePoolAfterTheProcessingThreads() {
        assertThat(InstancePropertyOverlay.poolSizeFor(Map.of())).isEqualTo(3);
        assertThat(InstancePropertyOverlay.poolSizeFor(Map.of("alfresco.reindex.concurrent-processors", "6"))).isEqualTo(7);
        assertThat(InstancePropertyOverlay.poolSizeFor(Map.of("alfresco.reindex.concurrentProcessors", "1"))).isEqualTo(3);
        assertThatThrownBy(() -> InstancePropertyOverlay.poolSizeFor(Map.of("alfresco.reindex.concurrentProcessors", "x")))
                .isInstanceOf(InvalidRegistryException.class);
    }

    @Test
    void putOverridesKeepsTheLaterSpelling() {
        Map<String, Object> properties = new LinkedHashMap<>(Map.of("alfresco.reindex.batchSize", "500"));
        Map<String, String> overrides = new LinkedHashMap<>();
        overrides.put("alfresco.reindex.batch-size", "10");

        InstancePropertyOverlay.putOverrides(properties, overrides);

        assertThat(properties).containsOnly(Map.entry("alfresco.reindex.batch-size", "10"));
    }
}
