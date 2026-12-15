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
package fr.becpg.search.indexer.datalist;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.reindexing.model.ReindexingEvent;

import fr.becpg.search.indexer.filter.ProcessorChainPostProcessor;

/**
 * Puts the changed line recorder in front of the upstream processor chain, the bean named {@value ProcessorChainPostProcessor#PROCESSORS_BEAN_NAME}.
 * <p>
 * The decoration happens after the initialization of the bean, so it wraps the chain the beCPG node filters were put in front of (before initialization) and sees the data list lines those filters drop. The recorder is looked up when the chain is created.
 */
public class LineRecordingPostProcessor implements BeanPostProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(LineRecordingPostProcessor.class);

    private final ObjectProvider<ChangedLineRecorder> recorder;

    /**
     * @param recorder the changed line recorder, resolved when the chain is created
     */
    public LineRecordingPostProcessor(ObjectProvider<ChangedLineRecorder> recorder) {
        this.recorder = recorder;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (!ProcessorChainPostProcessor.PROCESSORS_BEAN_NAME.equals(beanName) || !(bean instanceof ItemProcessor<?, ?> processor)
                || bean instanceof LineRecordingItemProcessor) {
            return bean;
        }
        LOGGER.info("Recording the data list lines read, in front of {}", processor.getClass().getSimpleName());
        return new LineRecordingItemProcessor(recorder.getObject(), asNodeProcessor(processor));
    }

    @SuppressWarnings("unchecked")
    private static ItemProcessor<AlfrescoNode, ReindexingEvent> asNodeProcessor(ItemProcessor<?, ?> processor) {
        return (ItemProcessor<AlfrescoNode, ReindexingEvent>) processor;
    }
}
