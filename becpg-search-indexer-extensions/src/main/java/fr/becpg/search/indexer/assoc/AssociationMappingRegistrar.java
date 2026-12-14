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
package fr.becpg.search.indexer.assoc;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.alfresco.elasticsearch.shared.translator.AlfrescoQualifiedNameTranslator;

/**
 * Makes sure every association field exists in the index mapping before a document carrying it is written.
 * <p>
 * The repository creates the index with {@code "dynamic": false}: a field missing from the mapping is kept in {@code _source} but cannot be searched, and adding the mapping later does not index the documents already written. Each new field is therefore mapped as a {@code keyword} carrying {@code meta.DecodedQualifiedName}, like the property fields of the repository, plus {@code meta.BecpgFieldKind = association} so the association fields are recognised after a restart.
 * <p>
 * Registration is idempotent and cached per index name. The cache is checked against the concrete index (name and UUID) at most once per {@code identityCheckIntervalMs}: when the index was deleted and recreated, or the alias moved to a fresh index, the cached state is dropped and the mapping read again, so the fields are mapped again in the new index. A field that would bring the mapping within {@code headroom} of {@code index.mapping.total_fields.limit}, or that the cluster refuses for good, is skipped with a WARN and not retried while the cached state lives; a transient refusal fails the chunk instead. When the limit cannot be read, the fallback never lies under the fields already mapped. Thread-safe.
 */
public class AssociationMappingRegistrar {

    private static final Logger LOGGER = LoggerFactory.getLogger(AssociationMappingRegistrar.class);

    /** OpenSearch default of {@code index.mapping.total_fields.limit}. */
    static final long DEFAULT_TOTAL_FIELDS_LIMIT = 1000;

    /** Fields allowed above the current count when the limit cannot be read: the actual limit is at least the current count. */
    static final long UNKNOWN_LIMIT_GROWTH = 200;

    /** Default delay between two checks that the cached state still describes the index behind the name. */
    public static final long DEFAULT_IDENTITY_CHECK_INTERVAL_MS = 60_000;

    private final AssociationIndexGateway gateway;
    private final Supplier<String> indexNameSupplier;
    private final long configuredLimit;
    private final int headroom;
    private final long identityCheckIntervalMs;
    private final LongSupplier clock;
    private final Map<String, IndexFieldState> states = new ConcurrentHashMap<>();

    /**
     * @param gateway the search engine calls
     * @param indexNameSupplier the name of the index written by the current step
     * @param configuredLimit the field limit to use, or 0 to read it from the index settings
     * @param headroom the number of fields kept free under the limit
     */
    public AssociationMappingRegistrar(AssociationIndexGateway gateway, Supplier<String> indexNameSupplier,
            long configuredLimit, int headroom) {
        this(gateway, indexNameSupplier, new RegistrarSettings(configuredLimit, headroom, DEFAULT_IDENTITY_CHECK_INTERVAL_MS),
                System::currentTimeMillis);
    }

    /**
     * @param gateway the search engine calls
     * @param indexNameSupplier the name of the index written by the current step
     * @param settings the field limit, headroom and identity check interval
     * @param clock the time source, in epoch milliseconds
     */
    public AssociationMappingRegistrar(AssociationIndexGateway gateway, Supplier<String> indexNameSupplier,
            RegistrarSettings settings, LongSupplier clock) {
        this.gateway = gateway;
        this.indexNameSupplier = indexNameSupplier;
        this.configuredLimit = settings.configuredLimit();
        this.headroom = settings.headroom();
        this.identityCheckIntervalMs = settings.identityCheckIntervalMs();
        this.clock = clock;
    }

    /**
     * Settings of the registrar.
     *
     * @param configuredLimit the field limit to use, or 0 to read it from the index settings
     * @param headroom the number of fields kept free under the limit
     * @param identityCheckIntervalMs the delay between two checks that the index behind the name did not change
     */
    public record RegistrarSettings(long configuredLimit, int headroom, long identityCheckIntervalMs) {
    }

    /**
     * Maps the association fields missing from the index.
     *
     * @param prefixedNames the {@code prefix:localName} of the association fields about to be written
     * @return the names that are mapped and can be written
     * @throws UncheckedIOException if the cluster cannot be reached
     */
    public Set<String> ensureFields(Collection<String> prefixedNames) {
        if (prefixedNames.isEmpty()) {
            return Set.of();
        }
        IndexFieldState state = currentState();
        Set<String> accepted = new HashSet<>();
        for (String prefixedName : prefixedNames) {
            if (state.isMapped(encode(prefixedName)) || register(state, prefixedName)) {
                accepted.add(prefixedName);
            }
        }
        return accepted;
    }

    /**
     * @return the {@code prefix:localName} of every association field mapped by this indexer in the current index
     * @throws UncheckedIOException if the mapping has to be read and the cluster cannot be reached
     */
    public Set<String> registeredAssociations() {
        return currentState().associationNames();
    }

    /**
     * Forgets the cached mappings, for instance after the index was recreated; the next write reads them again.
     */
    public void reset() {
        states.clear();
    }

    /**
     * @param prefixedName a {@code prefix:localName}
     * @return the field name in the index, encoded like the upstream property fields
     */
    static String encode(String prefixedName) {
        return AlfrescoQualifiedNameTranslator.encode(prefixedName);
    }

    /**
     * @param readLimit the limit read from the index settings, 0 when unknown
     * @param totalFields the number of fields already mapped
     * @return the limit to apply: the read one, else a fallback that never lies under the fields already mapped
     */
    static long fallbackLimit(long readLimit, long totalFields) {
        if (readLimit > 0) {
            return readLimit;
        }
        return Math.max(DEFAULT_TOTAL_FIELDS_LIMIT, totalFields + UNKNOWN_LIMIT_GROWTH);
    }

    private IndexFieldState currentState() {
        String index = indexNameSupplier.get();
        IndexFieldState state = states.computeIfAbsent(index, this::loadState);
        if (isStale(state)) {
            states.remove(index, state);
            return states.computeIfAbsent(index, this::loadState);
        }
        return state;
    }

    private boolean isStale(IndexFieldState state) {
        long now = clock.getAsLong();
        if (!state.isIdentityCheckDue(now, identityCheckIntervalMs)) {
            return false;
        }
        String identity = readIdentity(state.index());
        if (identity.equals(state.identity())) {
            state.markIdentityChecked(now);
            return false;
        }
        LOGGER.warn("Index {} changed ({} -> {}): reading its mapping again", state.index(), state.identity(), identity);
        return true;
    }

    private IndexFieldState loadState(String index) {
        try {
            String identity = gateway.readIndexIdentity(index);
            IndexMappingSnapshot snapshot = gateway.readMapping(index);
            long limit = resolveLimit(index, snapshot.totalFields());
            LOGGER.info("Index {}: {} mapped fields (limit {}), {} association fields already mapped", index,
                    snapshot.totalFields(), limit, snapshot.associationNames().size());
            return new IndexFieldState(index, snapshot, limit, identity, clock.getAsLong());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the mapping of index " + index, e);
        }
    }

    private String readIdentity(String index) {
        try {
            return gateway.readIndexIdentity(index);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the identity of index " + index, e);
        }
    }

    private long resolveLimit(String index, long totalFields) throws IOException {
        if (configuredLimit > 0) {
            return configuredLimit;
        }
        long readLimit = gateway.readTotalFieldsLimit(index);
        long limit = fallbackLimit(readLimit, totalFields);
        if (limit != readLimit) {
            LOGGER.error("index.mapping.total_fields.limit of {} unknown: using {} for {} mapped fields", index, limit, totalFields);
        }
        return limit;
    }

    private boolean register(IndexFieldState state, String prefixedName) {
        synchronized (state) {
            if (state.isMapped(encode(prefixedName))) {
                return true;
            }
            if (state.isRejected(prefixedName)) {
                return false;
            }
            if (!state.hasRoomForOneField(headroom)) {
                LOGGER.warn("Association {} not indexed: index {} has {} fields, limit {} minus headroom {}", prefixedName,
                        state.index(), state.totalFields(), state.totalFieldsLimit(), headroom);
                state.reject(prefixedName);
                return false;
            }
            return putField(state, prefixedName);
        }
    }

    private boolean putField(IndexFieldState state, String prefixedName) {
        try {
            gateway.putAssociationField(state.index(), prefixedName);
            state.addAssociation(prefixedName, encode(prefixedName));
            LOGGER.info("Mapped association field {} in index {}", prefixedName, state.index());
            return true;
        } catch (AssociationMappingRejectedException e) {
            LOGGER.warn("Association {} not indexed: index {} refused the mapping: {}", prefixedName, state.index(),
                    e.getMessage());
            state.reject(prefixedName);
            return false;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot map association field " + prefixedName + " in index " + state.index(), e);
        }
    }
}
