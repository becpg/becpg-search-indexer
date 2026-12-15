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

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Upstream and beCPG properties a registry entry may override for its own child.
 * <p>
 * Keys are compared in their canonical form (lower case, without {@code -} and {@code _}), as Spring Boot relaxed binding would bind them, so {@code watermark-index-name} cannot slip past a refusal of {@code watermarkIndexName}. Everything that identifies the instance (database, indices, repository URL, instance id) comes from the entry itself and can never be overridden.
 */
final class OverrideWhitelist {

    private static final Set<String> ALLOWED_KEYS = canonical(List.of("alfresco.reindex.batchSize",
            "alfresco.reindex.pageSize", "alfresco.reindex.concurrentProcessors", "alfresco.content.transform.timeout",
            "alfresco.content.transform.writeConcurrency", "alfresco.reindex.prefixes-file",
            "alfresco.accepted-content-media-types-cache.base-url"));

    private static final List<String> ALLOWED_PREFIXES = List.copyOf(canonical(List.of("alfresco.reindex.continuous.",
            "alfresco.content-indexing.filter.", "becpg.indexing.", "becpg.assoc.", "becpg.acl-tracking.",
            "becpg.namespaces.", "becpg.tenant.", "becpg.embedding.")));

    private static final Set<String> FORBIDDEN_KEYS = canonical(List.of("alfresco.reindex.continuous.watermarkIndexName"));

    private OverrideWhitelist() {
    }

    /**
     * @param key a property key as written in the registry
     * @return whether an entry may override it
     */
    static boolean isAllowed(String key) {
        String canonicalKey = canonical(key);
        if (FORBIDDEN_KEYS.contains(canonicalKey)) {
            return false;
        }
        if (ALLOWED_KEYS.contains(canonicalKey)) {
            return true;
        }
        for (String prefix : ALLOWED_PREFIXES) {
            if (canonicalKey.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param key a property key
     * @return its relaxed binding form: lower case, segments kept, dashes and underscores dropped
     */
    static String canonical(String key) {
        return key.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
    }

    private static Set<String> canonical(List<String> keys) {
        return Set.copyOf(keys.stream().map(OverrideWhitelist::canonical).toList());
    }
}
