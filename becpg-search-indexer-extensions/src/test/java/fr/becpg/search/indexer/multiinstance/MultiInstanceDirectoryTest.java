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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import fr.becpg.search.indexer.admin.InstanceList;
import fr.becpg.search.indexer.admin.InstanceServices;

class MultiInstanceDirectoryTest {

    private final InstanceServices services = new InstanceServices("inst1", null, null, null, null);
    private final RunningInstance child = new RunningInstance() {

        @Override
        public <T> Optional<T> bean(Class<T> type) {
            return type == InstanceServices.class ? Optional.of(type.cast(services)) : Optional.empty();
        }

        @Override
        public void close() {
            // nothing to close
        }
    };
    private final InstanceLifecycleManager manager = new InstanceLifecycleManager(definition -> child,
            new DirectExecutorService(), new InstanceLifecycleManager.LifecycleSettings(
                    new StartRetryPolicy(Duration.ofMinutes(1), Duration.ofMinutes(1)), Duration.ofSeconds(5)),
            Clock.systemUTC());
    private final InstanceRegistryLoader loader = mock(InstanceRegistryLoader.class);

    @Test
    void listsTheRegistryEntriesWithTheRegistryHealth() {
        when(loader.status()).thenReturn(new InstanceRegistryLoader.RegistryStatus("t", null, List.of("bad: reason")));
        start(definition("inst1"), definition("inst2"));

        InstanceList list = new MultiInstanceDirectory(manager, loader, "").list();

        assertThat(list.instances()).extracting(summary -> summary.id()).containsExactly("inst1", "inst2");
        assertThat(list.defaultInstance()).isNull();
        assertThat(list.registry().rejections()).containsExactly("bad: reason");
        manager.shutdown();
    }

    @Test
    void choosesTheOnlyInstanceOrTheConfiguredOneAsDefault() {
        start(definition("inst1"));

        assertThat(new MultiInstanceDirectory(manager, loader, " ").defaultInstanceId()).contains("inst1");
        assertThat(new MultiInstanceDirectory(manager, loader, "inst9").defaultInstanceId()).contains("inst9");
        manager.shutdown();
    }

    @Test
    void reachesTheAdminServicesOfARunningChild() {
        start(definition("inst1"));
        MultiInstanceDirectory directory = new MultiInstanceDirectory(manager, loader, "");

        assertThat(directory.running("inst1")).containsSame(services);
        assertThat(directory.running("other")).isEmpty();
        assertThat(directory.summary("inst1")).get().extracting(summary -> summary.state()).isEqualTo("RUNNING");
        manager.shutdown();
    }

    private void start(InstanceDefinition... definitions) {
        manager.accept(new InstanceRegistry(List.of(definitions), List.of()));
    }
}
