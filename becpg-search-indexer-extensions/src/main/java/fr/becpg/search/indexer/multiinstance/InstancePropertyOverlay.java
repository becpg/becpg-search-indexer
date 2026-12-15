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

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Properties placed first in the environment of a child context, so that the upstream single-instance graph indexes one registry entry (design section 5).
 * <p>
 * The child inherits everything else from the process (environment variables, {@code application.properties}): the OpenSearch URIs, the admin secret, the transform service... The registry overrides come last and win, except over the instance identity, which the whitelist keeps out of reach. The database pool always holds at least one connection more than the processing threads.
 */
public final class InstancePropertyOverlay {

    /** Property carrying the instance id, read by the beCPG beans of the child. */
    public static final String INSTANCE_ID = "becpg.indexer.instance-id";

    /** Processing threads per instance unless overridden. */
    static final int DEFAULT_CONCURRENT_PROCESSORS = 2;

    private static final String CONCURRENT_PROCESSORS = "alfresco.reindex.concurrentProcessors";
    private static final String POOL_SIZE = "spring.datasource.hikari.maximum-pool-size";
    private static final String SHARED_SECRET = "alfresco.content.transform.sharedSecret";
    private static final String POOL_NAME_PREFIX = "db-";
    private static final String BATCH_DB_PREFIX = "jdbc:hsqldb:mem:batch-";
    private static final String APPLICATION_NAME_PREFIX = "becpg-indexer-";
    private static final String FALSE = "false";
    private static final String TRUE = "true";
    private static final String NONE = "none";
    private static final String EMPTY = "";
    private static final String BATCH_SIZE = "500";

    private InstancePropertyOverlay() {
    }

    /**
     * Builds the overlay of an instance.
     *
     * @param definition the registry entry
     * @return the properties, in application order
     */
    public static Map<String, Object> of(InstanceDefinition definition) {
        Map<String, Object> properties = new LinkedHashMap<>();
        putIdentity(properties, definition);
        putDatabase(properties, definition);
        putIndices(properties, definition.indices());
        putRepository(properties, definition.repository());
        putTuning(properties);
        putOverrides(properties, definition.overrides());
        properties.put(POOL_SIZE, String.valueOf(poolSizeFor(definition.overrides())));
        return properties;
    }

    /**
     * @param overrides the overrides of the instance
     * @return the database pool size: one reader plus the processing threads, at least 3
     */
    static int poolSizeFor(Map<String, String> overrides) {
        String configured = null;
        for (Map.Entry<String, String> override : overrides.entrySet()) {
            if (OverrideWhitelist.canonical(override.getKey()).equals(OverrideWhitelist.canonical(CONCURRENT_PROCESSORS))) {
                configured = override.getValue();
            }
        }
        int processors = configured == null ? DEFAULT_CONCURRENT_PROCESSORS : parsePositive(configured);
        return Math.max(DEFAULT_CONCURRENT_PROCESSORS, processors) + 1;
    }

    /**
     * Applies the overrides, each replacing the overlay key it binds to whatever its spelling ({@code pageSize} replaces {@code pagesize}), so that the child never sees two candidates for one property.
     *
     * @param properties the overlay
     * @param overrides the registry overrides
     */
    static void putOverrides(Map<String, Object> properties, Map<String, String> overrides) {
        for (Map.Entry<String, String> override : overrides.entrySet()) {
            String canonicalKey = OverrideWhitelist.canonical(override.getKey());
            properties.keySet().removeIf(key -> OverrideWhitelist.canonical(key).equals(canonicalKey));
            properties.put(override.getKey(), override.getValue());
        }
    }

    private static int parsePositive(String value) {
        try {
            return Math.max(1, Integer.parseInt(value.trim()));
        } catch (NumberFormatException e) {
            throw new InvalidRegistryException(CONCURRENT_PROCESSORS + " must be an integer", e);
        }
    }

    private static void putIdentity(Map<String, Object> properties, InstanceDefinition definition) {
        properties.put(INSTANCE_ID, definition.id());
        properties.put("becpg.admin.instance-id", definition.id());
        properties.put("spring.application.name", APPLICATION_NAME_PREFIX + definition.id());
        properties.put("spring.main.web-application-type", NONE);
        properties.put("spring.main.banner-mode", "off");
        // Several contexts in one JVM would register the same MBean names
        properties.put("spring.jmx.enabled", FALSE);
        // The parent owns the sniffer of the shared OpenSearch client
        properties.put("spring.elasticsearch.restclient.sniffer.enabled", FALSE);
        properties.put("alfresco.reindex.jobName", EMPTY);
    }

    private static void putDatabase(Map<String, Object> properties, InstanceDefinition definition) {
        InstanceDefinition.DatabaseAccess database = definition.database();
        properties.put("spring.datasource.url", database.url());
        properties.put("spring.datasource.username", database.username());
        properties.put("spring.datasource.password", database.password());
        properties.put("alfresco.dbType", "mysql");
        properties.put("spring.datasource.hikari.pool-name", POOL_NAME_PREFIX + definition.id());
        properties.put("spring.datasource.hikari.minimum-idle", "0");
        properties.put("spring.datasource.hikari.idle-timeout", "60000");
        properties.put("spring.datasource.hikari.connection-timeout", "5000");
        properties.put("spring.datasource.hikari.initialization-fail-timeout", "-1");
        properties.put("spring.datasource.hikari.read-only", TRUE);
        properties.put("spring.batch.datasource.url", BATCH_DB_PREFIX + definition.id());
        properties.put("spring.batch.datasource.hikari.maximum-pool-size", "2");
    }

    private static void putIndices(Map<String, Object> properties, InstanceDefinition.InstanceIndices indices) {
        properties.put("elasticsearch.indexName", indices.content());
        properties.put("alfresco.reindex.continuous.watermarkIndexName", indices.state());
        properties.put("alfresco.reindex.dead-letter.indexName", indices.deadLetter());
    }

    private static void putRepository(Map<String, Object> properties, InstanceDefinition.RepositoryAccess repository) {
        properties.put("alfresco.repository.url", repository.url());
        if (!repository.sharedSecret().isEmpty()) {
            properties.put(SHARED_SECRET, repository.sharedSecret());
        }
    }

    private static void putTuning(Map<String, Object> properties) {
        properties.put(CONCURRENT_PROCESSORS, String.valueOf(DEFAULT_CONCURRENT_PROCESSORS));
        properties.put("alfresco.reindex.batchSize", BATCH_SIZE);
        properties.put("alfresco.reindex.pagesize", BATCH_SIZE);
        properties.put("alfresco.reindex.pathCacheSize", "5000");
        properties.put("alfresco.content.transform.writeConcurrency", "4");
    }
}
