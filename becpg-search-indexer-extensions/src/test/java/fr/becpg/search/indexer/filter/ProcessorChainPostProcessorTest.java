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

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.beans.factory.ObjectProvider;

import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.reindexing.model.ReindexingEvent;

class ProcessorChainPostProcessorTest {

    private final ItemProcessor<AlfrescoNode, ReindexingEvent> upstream = upstreamProcessor();

    @Test
    void runsTheFiltersBeforeTheUpstreamChain() throws Exception {
        AlfrescoNode node = new AlfrescoNode();
        ReindexingEvent event = mock(ReindexingEvent.class);
        when(upstream.process(node)).thenReturn(event);

        Object wrapped = postProcessor(List.of(kept -> kept))
                .postProcessBeforeInitialization(upstream, ProcessorChainPostProcessor.PROCESSORS_BEAN_NAME);

        assertInstanceOf(FilteringItemProcessor.class, wrapped);
        assertSame(event, asProcessor(wrapped).process(node));
    }

    @Test
    void neverCallsTheUpstreamChainForADroppedNode() throws Exception {
        AlfrescoNode node = new AlfrescoNode();

        Object wrapped = postProcessor(List.of(dropped -> null))
                .postProcessBeforeInitialization(upstream, ProcessorChainPostProcessor.PROCESSORS_BEAN_NAME);

        assertNull(asProcessor(wrapped).process(node));
        verify(upstream, never()).process(node);
    }

    @Test
    void leavesOtherBeansAlone() {
        assertSame(upstream, postProcessor(List.of()).postProcessBeforeInitialization(upstream, "otherProcessor"));
    }

    @SuppressWarnings("unchecked")
    private static ProcessorChainPostProcessor postProcessor(List<ItemProcessor<AlfrescoNode, AlfrescoNode>> filters) {
        ObjectProvider<ProcessorChainPostProcessor.NodeFilters> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(new ProcessorChainPostProcessor.NodeFilters(filters));
        return new ProcessorChainPostProcessor(provider);
    }

    @SuppressWarnings("unchecked")
    private static ItemProcessor<AlfrescoNode, ReindexingEvent> upstreamProcessor() {
        return mock(ItemProcessor.class);
    }

    @SuppressWarnings("unchecked")
    private static ItemProcessor<AlfrescoNode, ReindexingEvent> asProcessor(Object bean) {
        return (ItemProcessor<AlfrescoNode, ReindexingEvent>) bean;
    }
}
