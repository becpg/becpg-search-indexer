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
package fr.becpg.search.indexer.filter;

import java.util.List;

import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.beans.factory.InitializingBean;

import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.reindexing.model.ReindexingEvent;

/**
 * Runs the beCPG node filters before the upstream processor chain: a node a filter drops is never converted, never gets its paths resolved and never reaches the writers.
 * <p>
 * It is installed before the initialization of the upstream bean, so it forwards that initialization to the chain.
 */
public class FilteringItemProcessor implements ItemProcessor<AlfrescoNode, ReindexingEvent>, InitializingBean {

    private final List<ItemProcessor<AlfrescoNode, AlfrescoNode>> filters;
    private final ItemProcessor<AlfrescoNode, ReindexingEvent> delegate;

    /**
     * @param filters the node filters, run in order; each returns {@code null} to drop the node
     * @param delegate the upstream processor chain
     */
    public FilteringItemProcessor(List<ItemProcessor<AlfrescoNode, AlfrescoNode>> filters,
            ItemProcessor<AlfrescoNode, ReindexingEvent> delegate) {
        this.filters = List.copyOf(filters);
        this.delegate = delegate;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        if (delegate instanceof InitializingBean initializing) {
            initializing.afterPropertiesSet();
        }
    }

    @Override
    public ReindexingEvent process(AlfrescoNode node) throws Exception {
        AlfrescoNode kept = node;
        for (ItemProcessor<AlfrescoNode, AlfrescoNode> filter : filters) {
            kept = filter.process(kept);
            if (kept == null) {
                return null;
            }
        }
        return delegate.process(kept);
    }
}
