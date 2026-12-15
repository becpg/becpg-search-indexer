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

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Parses and validates the instance registry file.
 * <p>
 * An invalid file (not YAML, wrong shape, invalid {@code defaults}) is refused as a whole with an {@link InvalidRegistryException}, so the caller keeps the running set. An invalid entry is only skipped and reported in {@link InstanceRegistry#rejections()}: the other entries still apply. A duplicated id or node index name rejects the later entry. Entries with {@code enabled: false} are left out silently. The YAML is loaded with the {@link SafeConstructor}, which builds only maps, lists and scalars.
 * <pre>
 * defaults:
 *   indexPrefix: becpg-
 *   repositoryUrlTemplate: http://{id}-alfresco:8080/alfresco
 *   overrides: { alfresco.reindex.batchSize: 500 }
 * instances:
 *   - id: client-a
 *     db: { url: jdbc:mysql://mysql-client-a:3306/alfresco, username: alfresco, passwordFile: /etc/becpg-indexer/secrets/client-a-db }
 *     repository: { url: http://client-a-alfresco:8080/alfresco, sharedSecret: "..." }
 * </pre>
 */
public class InstanceRegistryParser {

    private static final String DEFAULTS = "defaults";
    private static final String INSTANCES = "instances";
    private static final String INDEX_PREFIX = "indexPrefix";
    private static final String REPOSITORY_URL_TEMPLATE = "repositoryUrlTemplate";
    private static final String OVERRIDES = "overrides";
    private static final String ENTRY_SEPARATOR = ": ";
    private static final String UNKNOWN_ENTRY = "entry #";

    private final InstanceEntryParser entryParser;

    /**
     * Creates a parser reading the secret files from the file system.
     */
    public InstanceRegistryParser() {
        this(path -> Files.readString(path));
    }

    /**
     * @param secretFiles reads the {@code passwordFile} and {@code sharedSecretFile} entries
     */
    InstanceRegistryParser(InstanceEntryParser.SecretFileReader secretFiles) {
        this.entryParser = new InstanceEntryParser(secretFiles);
    }

    /**
     * Parses the registry.
     *
     * @param text the content of the registry file
     * @return the valid entries and the rejections
     * @throws InvalidRegistryException when the file as a whole cannot be used
     */
    public InstanceRegistry parse(String text) {
        Map<String, Object> root = YamlValues.root(load(text));
        RegistryDefaults defaults = readDefaults(YamlValues.map(root, DEFAULTS));
        RegistryCollector collector = new RegistryCollector();
        List<?> entries = YamlValues.list(root, INSTANCES);
        for (int position = 0; position < entries.size(); position++) {
            collect(entries.get(position), position, defaults, collector);
        }
        return collector.toRegistry();
    }

    private static Object load(String text) {
        try {
            return new Yaml(new SafeConstructor(new LoaderOptions())).load(text);
        } catch (YAMLException e) {
            throw new InvalidRegistryException("the registry is not valid YAML", e);
        }
    }

    private static RegistryDefaults readDefaults(Map<String, Object> defaults) {
        String indexPrefix = YamlValues.string(defaults, INDEX_PREFIX);
        String template = YamlValues.string(defaults, REPOSITORY_URL_TEMPLATE);
        Map<String, String> overrides = InstanceEntryParser.checkOverrides(YamlValues.stringMap(defaults, OVERRIDES));
        return new RegistryDefaults(indexPrefix == null ? RegistryDefaults.DEFAULT_INDEX_PREFIX : indexPrefix, template,
                overrides);
    }

    private void collect(Object rawEntry, int position, RegistryDefaults defaults, RegistryCollector collector) {
        String label = UNKNOWN_ENTRY + (position + 1);
        try {
            Map<String, Object> entry = YamlValues.asMap(label, rawEntry);
            label = InstanceEntryParser.idOf(entry);
            if (YamlValues.bool(entry, InstanceEntryParser.ENABLED, true)) {
                collector.add(entryParser.parse(entry, defaults));
            }
        } catch (InvalidRegistryException e) {
            collector.reject(label + ENTRY_SEPARATOR + e.getMessage());
        }
    }

    /**
     * Accumulates the entries and refuses the duplicates.
     */
    private static final class RegistryCollector {

        private final List<InstanceDefinition> instances = new ArrayList<>();
        private final List<String> rejections = new ArrayList<>();
        private final Set<String> ids = new HashSet<>();
        private final Set<String> indexNames = new HashSet<>();

        void add(InstanceDefinition definition) {
            InstanceDefinition.InstanceIndices indices = definition.indices();
            if (ids.contains(definition.id())) {
                throw new InvalidRegistryException("duplicated id");
            }
            if (indexNames.contains(indices.content()) || indexNames.contains(indices.state())) {
                throw new InvalidRegistryException("index name already used by another instance");
            }
            ids.add(definition.id());
            indexNames.add(indices.content());
            indexNames.add(indices.state());
            instances.add(definition);
        }

        void reject(String message) {
            rejections.add(message);
        }

        InstanceRegistry toRegistry() {
            return new InstanceRegistry(instances, rejections);
        }
    }
}
