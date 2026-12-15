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
package fr.becpg.search.indexer.filter;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.reindexing.model.ReindexingEvent;

/**
 * Puts the beCPG node filters in front of the upstream processor chain, the bean named {@value #PROCESSORS_BEAN_NAME} built by {@code SharedBatchProcessingConfig#processors}.
 * <p>
 * Decorating the bean keeps the upstream configuration untouched: every step (time window, by id, ACL) still injects the same {@code processors} bean, and each filter decides by itself whether it applies to the running step. The filters are looked up when the chain is created, so this post-processor does not force the early creation of other beans.
 * <p>
 * The decoration happens before the initialization of the bean, so that the decorators applied after initialization (a test spy on {@code processors}, for instance) wrap the filtered chain and not the other way round.
 */
public class ProcessorChainPostProcessor implements BeanPostProcessor {

    /** Name of the upstream processor chain bean. */
    public static final String PROCESSORS_BEAN_NAME = "processors";

    private static final Logger LOGGER = LoggerFactory.getLogger(ProcessorChainPostProcessor.class);

    private final ObjectProvider<NodeFilters> filters;

    /**
     * @param filters the node filters, resolved when the chain is created
     */
    public ProcessorChainPostProcessor(ObjectProvider<NodeFilters> filters) {
        this.filters = filters;
    }

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) {
        if (!PROCESSORS_BEAN_NAME.equals(beanName) || !(bean instanceof ItemProcessor<?, ?> processor)
                || bean instanceof FilteringItemProcessor) {
            return bean;
        }
        List<ItemProcessor<AlfrescoNode, AlfrescoNode>> nodeFilters = filters.getObject().filters();
        LOGGER.info("beCPG node filters in front of the upstream processors: {}", nodeFilters.size());
        return new FilteringItemProcessor(nodeFilters, asNodeProcessor(processor));
    }

    @SuppressWarnings("unchecked")
    private static ItemProcessor<AlfrescoNode, ReindexingEvent> asNodeProcessor(ItemProcessor<?, ?> processor) {
        return (ItemProcessor<AlfrescoNode, ReindexingEvent>) processor;
    }

    /**
     * The node filters to run, in order.
     *
     * @param filters the filters
     */
    public record NodeFilters(List<ItemProcessor<AlfrescoNode, AlfrescoNode>> filters) {
    }
}
