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
package fr.becpg.search.indexer.embedding;

import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

import org.alfresco.reindexing.model.ReindexingEvent;

import fr.becpg.search.indexer.assoc.AssociationWriterPostProcessor;

/**
 * Wraps the upstream step writer, the bean named {@value AssociationWriterPostProcessor#WRITER_BEAN_NAME}, in an
 * {@link EmbeddingQueueingItemWriter}. It composes with the other beCPG decorations in any order: each forwards the whole
 * chunk and the stream callbacks to its delegate.
 */
public class EmbeddingWriterPostProcessor implements BeanPostProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(EmbeddingWriterPostProcessor.class);

    private final ObjectProvider<EmbeddingWriterFactory> factory;

    /**
     * @param factory builds the decorating writer, resolved when the writer is created
     */
    public EmbeddingWriterPostProcessor(ObjectProvider<EmbeddingWriterFactory> factory) {
        this.factory = factory;
    }

    /**
     * Builds the decorating writer around a delegate.
     */
    @FunctionalInterface
    public interface EmbeddingWriterFactory extends Function<ItemWriter<ReindexingEvent>, EmbeddingQueueingItemWriter> {
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (!AssociationWriterPostProcessor.WRITER_BEAN_NAME.equals(beanName) || !(bean instanceof ItemWriter<?> writer)
                || bean instanceof EmbeddingQueueingItemWriter) {
            return bean;
        }
        LOGGER.info("Indexing entity vectors: wrapping step writer {}", writer.getClass().getSimpleName());
        return factory.getObject().apply(asEventWriter(writer));
    }

    @SuppressWarnings("unchecked")
    private static ItemWriter<ReindexingEvent> asEventWriter(ItemWriter<?> writer) {
        return (ItemWriter<ReindexingEvent>) writer;
    }
}
