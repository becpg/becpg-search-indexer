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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class InstanceRegistryParserTest {

    private static final String DB = """
                db:
                  url: jdbc:mysql://mysql-%1$s:3306/alfresco
                  username: alfresco
                  password: pw-%1$s
            """;

    private final InstanceRegistryParser parser = new InstanceRegistryParser(InstanceRegistryParserTest::readSecretFile);

    private static String readSecretFile(Path path) throws IOException {
        if (path.toString().endsWith("missing")) {
            throw new IOException("no such file");
        }
        return "from-file-" + path.getFileName() + "\n";
    }

    private static String entry(String id) {
        return "  - id: " + id + "\n" + DB.formatted(id) + "    repository:\n      url: http://" + id + ":8080/alfresco\n";
    }

    @Test
    void readsAnEntryWithItsDefaults() {
        InstanceRegistry registry = parser.parse("instances:\n" + entry("client-a"));

        assertThat(registry.rejections()).isEmpty();
        InstanceDefinition definition = registry.instances().get(0);
        assertThat(definition.id()).isEqualTo("client-a");
        assertThat(definition.database().password()).isEqualTo("pw-client-a");
        assertThat(definition.indices()).isEqualTo(new InstanceDefinition.InstanceIndices("becpg-client-a",
                "becpg-indexer-state-client-a", "becpg-indexer-dlq-client-a"));
        assertThat(definition.repository().sharedSecret()).isEmpty();
    }

    @Test
    void appliesTheRegistryDefaults() {
        String yaml = """
                defaults:
                  indexPrefix: cell1-
                  repositoryUrlTemplate: http://{id}-alfresco:8080/alfresco
                  overrides:
                    alfresco.reindex.batchSize: 250
                instances:
                  - id: client-b
                    index: shared-alias
                    stateIndex: alfresco-reindex-state
                """ + DB.formatted("client-b");

        InstanceDefinition definition = parser.parse(yaml).instances().get(0);

        assertThat(definition.repository().url()).isEqualTo("http://client-b-alfresco:8080/alfresco");
        assertThat(definition.indices().content()).isEqualTo("shared-alias");
        assertThat(definition.indices().state()).isEqualTo("alfresco-reindex-state");
        assertThat(definition.overrides()).containsEntry("alfresco.reindex.batchSize", "250");
    }

    @Test
    void readsSecretsFromFiles() {
        String yaml = """
                instances:
                  - id: inst1
                    db: { url: "jdbc:mysql://db/alfresco", username: alfresco, passwordFile: /run/db-pw }
                    repository: { url: "http://inst1", sharedSecretFile: /run/search-secret }
                """;

        InstanceDefinition definition = parser.parse(yaml).instances().get(0);

        assertThat(definition.database().password()).isEqualTo("from-file-db-pw");
        assertThat(definition.repository().sharedSecret()).isEqualTo("from-file-search-secret");
    }

    @Test
    void skipsAnInvalidEntryButKeepsTheOthers() {
        String yaml = "instances:\n" + entry("good") + """
                  - id: bad
                    db: { url: "jdbc:postgresql://db/alfresco", username: alfresco }
                    repository: { url: "http://bad" }
                """;

        InstanceRegistry registry = parser.parse(yaml);

        assertThat(registry.instances()).extracting(InstanceDefinition::id).containsExactly("good");
        assertThat(registry.rejections()).singleElement().asString().startsWith("bad: db.url");
    }

    @Test
    void rejectsAnOverrideOutsideTheWhitelistWhateverItsSpelling() {
        String yaml = "instances:\n" + entry("inst1")
                + "    overrides:\n      alfresco.reindex.continuous.watermark-index-name: other\n";

        InstanceRegistry registry = parser.parse(yaml);

        assertThat(registry.instances()).isEmpty();
        assertThat(registry.rejections()).singleElement().asString().contains("is not allowed");
    }

    @Test
    void rejectsTheLaterEntryOfADuplicatedIdOrIndex() {
        String yaml = "instances:\n" + entry("inst1") + entry("inst1") + entry("inst2") + "    index: becpg-inst1\n";

        InstanceRegistry registry = parser.parse(yaml);

        assertThat(registry.instances()).extracting(InstanceDefinition::id).containsExactly("inst1");
        assertThat(registry.rejections()).containsExactly("inst1: duplicated id",
                "inst2: index name already used by another instance");
    }

    @Test
    void leavesOutDisabledEntries() {
        String yaml = "instances:\n" + entry("inst1") + "    enabled: false\n";

        InstanceRegistry registry = parser.parse(yaml);

        assertThat(registry.instances()).isEmpty();
        assertThat(registry.rejections()).isEmpty();
    }

    @Test
    void rejectsAnInvalidIdTenantsAllAndAnUnreadableSecretFile() {
        String yaml = """
                instances:
                  - id: Inst_1
                  - id: inst2
                    tenants: all
                  - id: inst3
                    db: { url: "jdbc:mysql://db/alfresco", username: alfresco, passwordFile: /run/missing }
                    repository: { url: "http://inst3" }
                """;

        List<String> rejections = parser.parse(yaml).rejections();

        assertThat(rejections).hasSize(3);
        assertThat(rejections.get(0)).startsWith("entry #1: entry without a valid id");
        assertThat(rejections.get(1)).startsWith("inst2: tenants 'all' is not supported");
        assertThat(rejections.get(2)).isEqualTo("inst3: passwordFile cannot be read");
    }

    @Test
    void refusesTheWholeFileWhenItIsNotUsable() {
        assertThatThrownBy(() -> parser.parse("instances: [ unclosed")).isInstanceOf(InvalidRegistryException.class);
        assertThatThrownBy(() -> parser.parse("instances: 3")).isInstanceOf(InvalidRegistryException.class);
        assertThatThrownBy(() -> parser.parse("defaults:\n  overrides:\n    spring.datasource.url: x\n"))
                .isInstanceOf(InvalidRegistryException.class);
    }

    @Test
    void readsAnEmptyFileAsNoInstance() {
        assertThat(parser.parse("")).isEqualTo(InstanceRegistry.EMPTY);
    }

    @Test
    void neverPrintsSecrets() {
        InstanceDefinition definition = parser.parse("instances:\n" + entry("inst1")
                + "    overrides:\n      alfresco.reindex.batchSize: 10\n").instances().get(0);

        assertThat(definition.toString()).doesNotContain("pw-inst1").contains("****");
    }

    @Test
    void changesTheFingerprintWhenASecretChanges() {
        InstanceDefinition first = parser.parse("instances:\n" + entry("inst1")).instances().get(0);
        InstanceDefinition same = parser.parse("instances:\n" + entry("inst1")).instances().get(0);
        InstanceDefinition changed = parser.parse("instances:\n" + entry("inst1").replace("pw-inst1", "new"))
                .instances().get(0);

        assertThat(first.fingerprint()).isEqualTo(same.fingerprint()).isNotEqualTo(changed.fingerprint());
    }
}
