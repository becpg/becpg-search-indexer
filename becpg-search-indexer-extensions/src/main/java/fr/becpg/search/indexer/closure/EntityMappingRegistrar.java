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
package fr.becpg.search.indexer.closure;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

import org.opensearch.client.opensearch._types.mapping.Property;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Makes sure the beCPG entity fields (nested data lists, closures) are mapped before a document carrying them is written.
 * <p>
 * The repository creates the index with {@code "dynamic": false}, so a field missing from the mapping would be kept in {@code _source} but not searchable. The whole beCPG mapping is put once per concrete index: putting an existing field again with the same definition is a no-op, and a nested field receives the sub-fields added to the configuration. The concrete index (name and UUID) is checked again at most once per interval, so a recreated index is mapped again. A permanent refusal (conflicting field, field limit) is logged once and switches the enrichment off for that index instead of blocking the indexing; a transient failure fails the chunk. Thread-safe.
 */
public class EntityMappingRegistrar {

    private static final Logger LOGGER = LoggerFactory.getLogger(EntityMappingRegistrar.class);

    private final EntityDocumentGateway gateway;
    private final IndexIdentityReader identityReader;
    private final Map<String, Property> properties;
    private final RegistrarSettings settings;
    private final Map<String, MappingState> states = new ConcurrentHashMap<>();

    /**
     * @param gateway the search engine calls
     * @param identityReader reads the concrete indices behind a name
     * @param properties the beCPG fields to map, by top-level name
     * @param settings the identity check interval and the clock
     */
    public EntityMappingRegistrar(EntityDocumentGateway gateway, IndexIdentityReader identityReader,
            Map<String, Property> properties, RegistrarSettings settings) {
        this.gateway = gateway;
        this.identityReader = identityReader;
        this.properties = Map.copyOf(properties);
        this.settings = settings;
    }

    /**
     * Reads the identity of the concrete indices behind a name.
     */
    @FunctionalInterface
    public interface IndexIdentityReader {

        /**
         * @param index the index or alias name
         * @return the concrete index names and UUIDs, in a stable order
         * @throws IOException if the cluster cannot be reached
         */
        String read(String index) throws IOException;
    }

    /**
     * @param identityCheckIntervalMs the delay between two checks that the index behind the name did not change
     * @param clock the time source, in epoch milliseconds
     */
    public record RegistrarSettings(long identityCheckIntervalMs, LongSupplier clock) {
    }

    /**
     * Maps the beCPG fields in the index when it was not done yet for its current identity.
     *
     * @param index the index or alias name written by the current step
     * @return whether the fields are mapped and can be written
     * @throws UncheckedIOException if the cluster cannot be reached or fails transiently
     */
    public boolean ensureMapping(String index) {
        MappingState state = states.get(index);
        long now = settings.clock().getAsLong();
        if (state != null && now - state.checkedAt() < settings.identityCheckIntervalMs()) {
            return state.mapped();
        }
        synchronized (this) {
            String identity = readIdentity(index);
            MappingState current = states.get(index);
            if (current != null && identity.equals(current.identity())) {
                states.put(index, new MappingState(identity, current.mapped(), now));
                return current.mapped();
            }
            boolean mapped = putMapping(index);
            states.put(index, new MappingState(identity, mapped, now));
            return mapped;
        }
    }

    private String readIdentity(String index) {
        try {
            return identityReader.read(index);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the identity of index " + index, e);
        }
    }

    private boolean putMapping(String index) {
        try {
            gateway.ensureNestedFieldsLimit(index, nestedFieldCount());
            gateway.putMapping(index, properties);
            LOGGER.info("Mapped {} beCPG entity fields in index {}", properties.size(), index);
            return true;
        } catch (EntityMappingRejectedException e) {
            LOGGER.error("beCPG data list and closure fields not indexed: index {} refused their mapping: {}", index,
                    e.getCause() == null ? e.getMessage() : e.getCause().getMessage());
            return false;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot map the beCPG entity fields in index " + index, e);
        }
    }

    private int nestedFieldCount() {
        int nested = 0;
        for (Property property : properties.values()) {
            if (property.isNested()) {
                nested++;
            }
        }
        return nested;
    }

    private record MappingState(String identity, boolean mapped, long checkedAt) {
    }
}
