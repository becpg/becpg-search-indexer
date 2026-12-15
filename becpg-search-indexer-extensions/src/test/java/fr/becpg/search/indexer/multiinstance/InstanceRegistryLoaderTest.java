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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class InstanceRegistryLoaderTest {

    private static final String VALID = """
            instances:
              - id: inst1
                db: { url: "jdbc:mysql://db/alfresco", username: alfresco, password: pw }
                repository: { url: "http://inst1" }
            """;

    private final List<InstanceRegistry> applied = new ArrayList<>();
    private final MutableSource source = new MutableSource();
    private final InstanceRegistryLoader loader = new InstanceRegistryLoader(source, new InstanceRegistryParser(), applied::add,
            Clock.fixed(Instant.parse("2026-12-15T10:00:00Z"), ZoneOffset.UTC));

    @Test
    void appliesEachValidRegistry() {
        source.text = VALID;

        loader.poll();

        assertThat(applied).singleElement().extracting(registry -> registry.instances().size()).isEqualTo(1);
        assertThat(loader.status()).isEqualTo(new InstanceRegistryLoader.RegistryStatus("2026-12-15T10:00:00Z", null, List.of()));
    }

    @Test
    void keepsTheLastValidRegistryWhenTheFileBreaks() {
        source.text = VALID;
        loader.poll();
        source.text = "instances: [ broken";

        loader.poll();

        assertThat(applied).hasSize(2);
        assertThat(applied.get(1)).isEqualTo(applied.get(0));
        assertThat(loader.status().lastError()).startsWith("InvalidRegistryException");
        assertThat(loader.status().loadedAt()).isEqualTo("2026-12-15T10:00:00Z");
    }

    @Test
    void appliesAnEmptyRegistryWhenTheFileIsMissingAtStart() {
        source.failure = new IOException("missing");

        loader.poll();

        assertThat(applied).containsExactly(InstanceRegistry.EMPTY);
        assertThat(loader.status().lastError()).isEqualTo("IOException: missing");
    }

    @Test
    void reportsTheRejectedEntries() {
        source.text = VALID + "  - id: bad\n";

        loader.poll();

        assertThat(loader.status().rejections()).singleElement().asString().startsWith("bad: ");
    }

    private static final class MutableSource implements InstanceRegistryLoader.RegistrySource {

        private String text = "";
        private IOException failure;

        @Override
        public String read() throws IOException {
            if (failure != null) {
                throw failure;
            }
            return text;
        }

        @Override
        public String describe() {
            return "test";
        }
    }
}
