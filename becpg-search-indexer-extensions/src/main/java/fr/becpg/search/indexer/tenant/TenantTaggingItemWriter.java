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
package fr.becpg.search.indexer.tenant;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.alfresco.reindexing.model.ReindexingEvent;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.item.ItemStream;
import org.springframework.batch.infrastructure.item.ItemStreamException;
import org.springframework.batch.infrastructure.item.ItemStreamWriter;
import org.springframework.batch.infrastructure.item.ItemWriter;

/**
 * Decorates the upstream {@code writer} bean: maps the tenant field, marks the events of tenant nodes with their tenant ({@link TenantMarker}), then lets the upstream writers index the chunk. The writer is the only point of the step that sees a whole chunk, so the stores are read with one query per chunk.
 */
public class TenantTaggingItemWriter implements ItemStreamWriter<ReindexingEvent> {

    private final ItemWriter<ReindexingEvent> delegate;
    private final TenantResolver resolver;
    private final TenantMappingRegistrar registrar;

    /**
     * @param delegate the upstream writer
     * @param resolver resolves the tenant of the nodes
     * @param registrar maps the tenant field
     */
    public TenantTaggingItemWriter(ItemWriter<ReindexingEvent> delegate, TenantResolver resolver,
            TenantMappingRegistrar registrar) {
        this.delegate = delegate;
        this.resolver = resolver;
        this.registrar = registrar;
    }

    @Override
    public void write(Chunk<? extends ReindexingEvent> chunk) throws Exception {
        registrar.ensureMapped();
        Map<Long, String> tenants = resolver.tenantsOf(nodeIdsOf(chunk.getItems()));
        if (tenants.isEmpty()) {
            delegate.write(chunk);
            return;
        }
        List<ReindexingEvent> marked = new ArrayList<>(chunk.size());
        for (ReindexingEvent event : chunk.getItems()) {
            String tenant = tenants.get(event.getNodeDbId());
            marked.add(tenant == null ? event : TenantMarker.mark(event, tenant));
        }
        delegate.write(new Chunk<>(marked));
    }

    @Override
    public void open(ExecutionContext executionContext) throws ItemStreamException {
        if (delegate instanceof ItemStream stream) {
            stream.open(executionContext);
        }
    }

    @Override
    public void update(ExecutionContext executionContext) throws ItemStreamException {
        if (delegate instanceof ItemStream stream) {
            stream.update(executionContext);
        }
    }

    @Override
    public void close() throws ItemStreamException {
        if (delegate instanceof ItemStream stream) {
            stream.close();
        }
    }

    /**
     * @return the upstream writer
     */
    public ItemWriter<ReindexingEvent> getDelegate() {
        return delegate;
    }

    private static Set<Long> nodeIdsOf(List<? extends ReindexingEvent> events) {
        Set<Long> nodeIds = new LinkedHashSet<>();
        for (ReindexingEvent event : events) {
            if (event.getNodeDbId() != null) {
                nodeIds.add(event.getNodeDbId());
            }
        }
        return nodeIds;
    }
}
