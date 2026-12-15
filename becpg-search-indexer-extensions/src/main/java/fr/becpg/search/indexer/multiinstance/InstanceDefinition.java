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

import java.util.Map;
import java.util.TreeMap;

/**
 * One validated entry of the instance registry: an Alfresco repository indexed by its own child context.
 * <p>
 * {@link #toString()} and the nested records never print a password or a shared secret.
 *
 * @param id the instance id ({@code [a-z0-9][a-z0-9-]{0,39}}), part of the index names, the logs and the admin URLs
 * @param database the repository database
 * @param repository the repository HTTP endpoint
 * @param indices the OpenSearch indices of the instance
 * @param overrides the whitelisted upstream properties, registry defaults first then the entry's own
 * @param fingerprint SHA-256 of every effective setting, secrets included: two entries with the same fingerprint run the same child
 */
public record InstanceDefinition(String id, DatabaseAccess database, RepositoryAccess repository, InstanceIndices indices,
        Map<String, String> overrides, String fingerprint) {

    private static final String MASK = "****";

    /**
     * Copies the overrides so that the definition stays immutable.
     */
    public InstanceDefinition {
        overrides = Map.copyOf(overrides);
    }

    /**
     * Builds a definition and computes its fingerprint.
     *
     * @param id the instance id
     * @param database the repository database
     * @param repository the repository HTTP endpoint
     * @param indices the OpenSearch indices
     * @param overrides the whitelisted upstream properties
     * @return the definition
     */
    public static InstanceDefinition of(String id, DatabaseAccess database, RepositoryAccess repository,
            InstanceIndices indices, Map<String, String> overrides) {
        String fingerprint = InstanceFingerprint.of(id, database, repository, indices, new TreeMap<>(overrides));
        return new InstanceDefinition(id, database, repository, indices, overrides, fingerprint);
    }

    @Override
    public String toString() {
        return "InstanceDefinition[id=" + id + ", database=" + database + ", repository=" + repository + ", indices="
                + indices + ", overrides=" + overrides.keySet() + "]";
    }

    /**
     * Connection to the repository database.
     *
     * @param url the JDBC URL ({@code jdbc:mysql:...})
     * @param username the database user
     * @param password the database password, never printed
     */
    public record DatabaseAccess(String url, String username, String password) {

        @Override
        public String toString() {
            return "DatabaseAccess[url=" + url + ", username=" + username + ", password=" + MASK + "]";
        }
    }

    /**
     * HTTP endpoint of the repository, used for the content text and the namespace prefixes.
     *
     * @param url the repository base URL, context path included ({@code http://host:8080/alfresco})
     * @param sharedSecret the search shared secret ({@code X-Alfresco-Search-Secret}), empty to keep the process-wide one; never printed
     */
    public record RepositoryAccess(String url, String sharedSecret) {

        @Override
        public String toString() {
            return "RepositoryAccess[url=" + url + ", sharedSecret=" + (sharedSecret.isEmpty() ? "" : MASK) + "]";
        }
    }

    /**
     * OpenSearch indices of one instance.
     *
     * @param content the node index, the one the repository searches
     * @param state the watermark index
     * @param deadLetter the dead-letter index
     */
    public record InstanceIndices(String content, String state, String deadLetter) {
    }
}
