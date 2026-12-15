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
package fr.becpg.search.indexer.tenant;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Resolves the tenant of the nodes of a chunk.
 * <p>
 * A repository without tenant store, the case of every beCPG instance today, costs one {@code count(*)} on {@code alf_store} per {@code storeCheckInterval} and no query per chunk. Otherwise the stores of the chunk are read with one query per batch of node ids. Thread-safe.
 */
public class TenantResolver {

    private static final Logger LOGGER = LoggerFactory.getLogger(TenantResolver.class);

    private final TenantStoreReader reader;
    private final Duration storeCheckInterval;
    private final Clock clock;
    private Instant nextStoreCheck = Instant.MIN;
    private boolean tenantStores;

    /**
     * @param reader the repository database
     * @param storeCheckInterval how often the existence of tenant stores is checked again
     * @param clock the clock
     */
    public TenantResolver(TenantStoreReader reader, Duration storeCheckInterval, Clock clock) {
        this.reader = reader;
        this.storeCheckInterval = storeCheckInterval;
        this.clock = clock;
    }

    /**
     * @param nodeIds node database ids
     * @return the tenant domain of the nodes that belong to a tenant; a node absent from the map belongs to the default domain
     */
    public Map<Long, String> tenantsOf(Collection<Long> nodeIds) {
        if (nodeIds.isEmpty() || !hasTenantStores()) {
            return Map.of();
        }
        Map<Long, String> tenants = new HashMap<>();
        for (Map.Entry<Long, String> store : reader.storeIdentifiersOf(nodeIds).entrySet()) {
            String tenant = TenantDomain.ofStoreIdentifier(store.getValue());
            if (!TenantDomain.DEFAULT.equals(tenant)) {
                tenants.put(store.getKey(), tenant);
            }
        }
        return tenants;
    }

    private synchronized boolean hasTenantStores() {
        Instant now = clock.instant();
        if (!now.isBefore(nextStoreCheck)) {
            boolean found = reader.hasTenantStores();
            if (found != tenantStores || nextStoreCheck == Instant.MIN) {
                LOGGER.info("Repository tenant stores: {}", found ? "present, nodes are resolved by store" : "none");
            }
            tenantStores = found;
            nextStoreCheck = now.plus(storeCheckInterval);
        }
        return tenantStores;
    }
}
