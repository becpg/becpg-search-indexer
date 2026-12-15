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

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Turns one {@code instances[]} entry of the registry into an {@link InstanceDefinition}, or rejects it with an {@link InvalidRegistryException} naming the reason.
 * <p>
 * Passwords and shared secrets are read inline or from a file ({@code passwordFile}, {@code sharedSecretFile}), so that they can come from separate Kubernetes Secret keys.
 */
final class InstanceEntryParser {

    static final String ID = "id";
    static final String ENABLED = "enabled";

    private static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9][a-z0-9-]{0,39}");
    private static final Pattern INDEX_PATTERN = Pattern.compile("[a-z0-9][a-z0-9._-]{0,254}");
    private static final String JDBC_MYSQL = "jdbc:mysql:";
    private static final String ID_PLACEHOLDER = "{id}";
    private static final String STATE_INDEX_PREFIX = "becpg-indexer-state-";
    private static final String DEAD_LETTER_INDEX_PREFIX = "becpg-indexer-dlq-";
    private static final String DB = "db";
    private static final String DB_URL = "url";
    private static final String DB_USERNAME = "username";
    private static final String DB_PASSWORD = "password";
    private static final String DB_PASSWORD_FILE = "passwordFile";
    private static final String REPOSITORY = "repository";
    private static final String REPOSITORY_URL = "url";
    private static final String SHARED_SECRET = "sharedSecret";
    private static final String SHARED_SECRET_FILE = "sharedSecretFile";
    private static final String INDEX = "index";
    private static final String STATE_INDEX = "stateIndex";
    private static final String TENANTS = "tenants";
    private static final String TENANTS_NONE = "none";
    private static final String OVERRIDES = "overrides";
    private static final String EMPTY = "";

    private final SecretFileReader secretFiles;

    /**
     * @param secretFiles reads the {@code passwordFile} and {@code sharedSecretFile} entries
     */
    InstanceEntryParser(SecretFileReader secretFiles) {
        this.secretFiles = secretFiles;
    }

    /**
     * @param entry the entry
     * @return its id, validated
     */
    static String idOf(Map<String, Object> entry) {
        String id = YamlValues.string(entry, ID);
        if (id == null || !ID_PATTERN.matcher(id).matches()) {
            throw new InvalidRegistryException("entry without a valid id ([a-z0-9][a-z0-9-]{0,39})");
        }
        return id;
    }

    /**
     * Validates an entry.
     *
     * @param entry the entry, whose id is valid
     * @param defaults the registry defaults
     * @return the definition
     * @throws InvalidRegistryException when the entry cannot be used
     */
    InstanceDefinition parse(Map<String, Object> entry, RegistryDefaults defaults) {
        String id = idOf(entry);
        checkTenants(entry);
        InstanceDefinition.DatabaseAccess database = readDatabase(YamlValues.map(entry, DB));
        InstanceDefinition.RepositoryAccess repository = readRepository(id, YamlValues.map(entry, REPOSITORY), defaults);
        InstanceDefinition.InstanceIndices indices = readIndices(id, entry, defaults);
        Map<String, String> overrides = mergeOverrides(defaults.overrides(), YamlValues.stringMap(entry, OVERRIDES));
        InstancePropertyOverlay.poolSizeFor(overrides);
        return InstanceDefinition.of(id, database, repository, indices, overrides);
    }

    /**
     * Checks every key of an override map against the whitelist.
     *
     * @param overrides the overrides
     * @return the same map
     */
    static Map<String, String> checkOverrides(Map<String, String> overrides) {
        for (String key : overrides.keySet()) {
            if (!OverrideWhitelist.isAllowed(key)) {
                throw new InvalidRegistryException("override '" + key + "' is not allowed");
            }
        }
        return overrides;
    }

    private static void checkTenants(Map<String, Object> entry) {
        String tenants = YamlValues.string(entry, TENANTS);
        if (tenants != null && !TENANTS_NONE.equals(tenants)) {
            throw new InvalidRegistryException("tenants '" + tenants
                    + "' is not supported: the connector reads the default domain stores only (design section 10)");
        }
    }

    private InstanceDefinition.DatabaseAccess readDatabase(Map<String, Object> db) {
        String url = YamlValues.string(db, DB_URL);
        if (url == null || !url.startsWith(JDBC_MYSQL)) {
            throw new InvalidRegistryException("db.url must start with " + JDBC_MYSQL);
        }
        String username = YamlValues.string(db, DB_USERNAME);
        if (username == null) {
            throw new InvalidRegistryException("db.username is missing");
        }
        return new InstanceDefinition.DatabaseAccess(url, username, secret(db, DB_PASSWORD, DB_PASSWORD_FILE));
    }

    private InstanceDefinition.RepositoryAccess readRepository(String id, Map<String, Object> repository,
            RegistryDefaults defaults) {
        String url = YamlValues.string(repository, REPOSITORY_URL);
        if (url == null && defaults.repositoryUrlTemplate() != null) {
            url = defaults.repositoryUrlTemplate().replace(ID_PLACEHOLDER, id);
        }
        if (url == null) {
            throw new InvalidRegistryException("repository.url is missing and defaults.repositoryUrlTemplate is not set");
        }
        return new InstanceDefinition.RepositoryAccess(url, secret(repository, SHARED_SECRET, SHARED_SECRET_FILE));
    }

    private static InstanceDefinition.InstanceIndices readIndices(String id, Map<String, Object> entry,
            RegistryDefaults defaults) {
        String content = valueOr(YamlValues.string(entry, INDEX), defaults.indexPrefix() + id);
        String state = valueOr(YamlValues.string(entry, STATE_INDEX), STATE_INDEX_PREFIX + id);
        return new InstanceDefinition.InstanceIndices(checkIndex(INDEX, content), checkIndex(STATE_INDEX, state),
                DEAD_LETTER_INDEX_PREFIX + id);
    }

    private static String checkIndex(String key, String name) {
        if (!INDEX_PATTERN.matcher(name).matches()) {
            throw new InvalidRegistryException(key + " '" + name + "' is not a valid lower-case index name");
        }
        return name;
    }

    private static Map<String, String> mergeOverrides(Map<String, String> defaults, Map<String, String> own) {
        Map<String, String> merged = new LinkedHashMap<>(defaults);
        merged.putAll(checkOverrides(own));
        return merged;
    }

    private String secret(Map<String, Object> section, String inlineKey, String fileKey) {
        String inline = YamlValues.string(section, inlineKey);
        String file = YamlValues.string(section, fileKey);
        if (inline != null && file != null) {
            throw new InvalidRegistryException(inlineKey + " and " + fileKey + " are both set");
        }
        if (file == null) {
            return valueOr(inline, EMPTY);
        }
        try {
            return secretFiles.read(Path.of(file)).strip();
        } catch (IOException e) {
            throw new InvalidRegistryException(fileKey + " cannot be read", e);
        }
    }

    private static String valueOr(String value, String fallback) {
        return value == null ? fallback : value;
    }

    /**
     * Reads a secret file.
     */
    @FunctionalInterface
    interface SecretFileReader {

        /**
         * @param path the file
         * @return its content
         * @throws IOException when the file cannot be read
         */
        String read(Path path) throws IOException;
    }
}
