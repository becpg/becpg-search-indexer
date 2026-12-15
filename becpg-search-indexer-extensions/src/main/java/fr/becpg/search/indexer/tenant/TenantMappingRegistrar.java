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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Maps {@value TenantDomain#FIELD} as a {@code keyword} in the node index before the first document carrying it is written: the repository creates the index with {@code "dynamic": false}, so an unmapped field would stay in {@code _source} without being searchable.
 * <p>
 * The mapping is put once per index name and process (putting an identical mapping again is a no-op for OpenSearch). A refusal for good (the field already mapped with another type) is logged once and not retried; a transient failure fails the chunk, which is retried. Thread-safe.
 */
public class TenantMappingRegistrar {

    private static final Logger LOGGER = LoggerFactory.getLogger(TenantMappingRegistrar.class);

    private final TenantMappingGateway gateway;
    private final Supplier<String> indexName;
    private final Set<String> handledIndices = ConcurrentHashMap.newKeySet();

    /**
     * @param gateway the search engine call
     * @param indexName the node index written by the current step
     */
    public TenantMappingRegistrar(TenantMappingGateway gateway, Supplier<String> indexName) {
        this.gateway = gateway;
        this.indexName = indexName;
    }

    /**
     * Maps the tenant field in the current node index unless already done.
     *
     * @throws UncheckedIOException when the cluster cannot be reached
     */
    public void ensureMapped() {
        String index = indexName.get();
        if (handledIndices.contains(index)) {
            return;
        }
        try {
            gateway.putKeywordField(index, TenantDomain.FIELD);
            LOGGER.info("Mapped {} as keyword in index {}", TenantDomain.FIELD, index);
        } catch (TenantMappingGateway.MappingRejectedException e) {
            LOGGER.warn("{} not mapped in index {}, it will not be searchable: {}", TenantDomain.FIELD, index, e.getMessage());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot map " + TenantDomain.FIELD + " in index " + index, e);
        }
        handledIndices.add(index);
    }

    /**
     * Forgets the indices already handled, for instance after an index was recreated.
     */
    public void reset() {
        handledIndices.clear();
    }
}
