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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;

/**
 * SHA-256 fingerprint of the effective settings of an instance, secrets included, so that a changed password restarts the child.
 * <p>
 * Each value is written with its length in front, so that no two different setting sets can produce the same input.
 */
final class InstanceFingerprint {

    private static final String ALGORITHM = "SHA-256";

    private InstanceFingerprint() {
    }

    /**
     * Computes the fingerprint.
     *
     * @param id the instance id
     * @param database the repository database
     * @param repository the repository endpoint
     * @param indices the indices
     * @param overrides the overrides, sorted by key
     * @return the lower-case hexadecimal digest
     */
    static String of(String id, InstanceDefinition.DatabaseAccess database, InstanceDefinition.RepositoryAccess repository,
            InstanceDefinition.InstanceIndices indices, SortedMap<String, String> overrides) {
        List<String> values = new ArrayList<>(List.of(id, database.url(), database.username(), database.password(),
                repository.url(), repository.sharedSecret(), indices.content(), indices.state(), indices.deadLetter()));
        for (Map.Entry<String, String> override : overrides.entrySet()) {
            values.add(override.getKey());
            values.add(override.getValue());
        }
        return sha256(values);
    }

    /**
     * @param text any text
     * @return the lower-case hexadecimal SHA-256 of its UTF-8 bytes
     */
    static String sha256(String text) {
        return HexFormat.of().formatHex(digest().digest(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static String sha256(List<String> values) {
        StringBuilder input = new StringBuilder();
        for (String value : values) {
            String safe = value == null ? "" : value;
            input.append(safe.length()).append(':').append(safe).append(';');
        }
        return sha256(input.toString());
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance(ALGORITHM);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("The JDK has no " + ALGORITHM, e);
        }
    }
}
