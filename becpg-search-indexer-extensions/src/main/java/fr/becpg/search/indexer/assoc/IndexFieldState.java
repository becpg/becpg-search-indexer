/*-
 * #%L
 * beCPG Search Indexer :: Extensions
 * %%
 * Copyright (C) 2026 beCPG
 * %%
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Lesser Public License for more details.
 * 
 * You should have received a copy of the GNU General Lesser Public
 * License along with this program.  If not, see
 * <http://www.gnu.org/licenses/lgpl-3.0.html>.
 * #L%
 */
package fr.becpg.search.indexer.assoc;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory view of the fields of one index, so each association field is mapped once per process.
 * <p>
 * Reads are lock-free; the registrar serialises the registrations by synchronising on the instance.
 */
class IndexFieldState {

    private final String index;
    private final long totalFieldsLimit;
    private final Set<String> mappedFields = ConcurrentHashMap.newKeySet();
    private final Set<String> associationNames = ConcurrentHashMap.newKeySet();
    private final Set<String> rejectedNames = ConcurrentHashMap.newKeySet();
    private final String identity;
    private volatile long totalFields;
    private volatile long identityCheckedAtMs;

    /**
     * @param index the index or alias name
     * @param snapshot the mapping read from the cluster
     * @param totalFieldsLimit the field limit of the index
     * @param identity the concrete indices and UUIDs the mapping was read from
     * @param loadedAtMs when the mapping was read, in epoch milliseconds
     */
    IndexFieldState(String index, IndexMappingSnapshot snapshot, long totalFieldsLimit, String identity, long loadedAtMs) {
        this.index = index;
        this.totalFieldsLimit = totalFieldsLimit;
        this.identity = identity;
        this.identityCheckedAtMs = loadedAtMs;
        this.mappedFields.addAll(snapshot.fieldNames());
        this.associationNames.addAll(snapshot.associationNames());
        this.totalFields = snapshot.totalFields();
    }

    String index() {
        return index;
    }

    String identity() {
        return identity;
    }

    boolean isIdentityCheckDue(long nowMs, long intervalMs) {
        return nowMs - identityCheckedAtMs >= intervalMs;
    }

    void markIdentityChecked(long nowMs) {
        identityCheckedAtMs = nowMs;
    }

    long totalFields() {
        return totalFields;
    }

    long totalFieldsLimit() {
        return totalFieldsLimit;
    }

    boolean isMapped(String encodedName) {
        return mappedFields.contains(encodedName);
    }

    boolean isRejected(String prefixedName) {
        return rejectedNames.contains(prefixedName);
    }

    boolean hasRoomForOneField(int headroom) {
        return totalFields + 1 <= totalFieldsLimit - headroom;
    }

    void addAssociation(String prefixedName, String encodedName) {
        mappedFields.add(encodedName);
        associationNames.add(prefixedName);
        totalFields++;
    }

    void reject(String prefixedName) {
        rejectedNames.add(prefixedName);
    }

    Set<String> associationNames() {
        return new HashSet<>(associationNames);
    }
}
