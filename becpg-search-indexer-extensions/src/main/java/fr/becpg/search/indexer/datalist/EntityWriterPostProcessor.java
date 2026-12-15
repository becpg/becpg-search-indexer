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
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

import org.alfresco.reindexing.model.ReindexingEvent;

import fr.becpg.search.indexer.assoc.AssociationWriterPostProcessor;

/**
 * Wraps the upstream step writer, the bean named {@value AssociationWriterPostProcessor#WRITER_BEAN_NAME}, in an {@link EntityEnrichingItemWriter}.
 * <p>
 * It composes with the association decoration in either order: both forward the whole chunk and the stream callbacks to their delegate. The collaborators are looked up when the writer is created.
 */
public class EntityWriterPostProcessor implements BeanPostProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(EntityWriterPostProcessor.class);

    private final ObjectProvider<EntityEnrichingItemWriterFactory> factory;

    /**
     * @param factory builds the decorating writer, resolved when the writer is created
     */
    public EntityWriterPostProcessor(ObjectProvider<EntityEnrichingItemWriterFactory> factory) {
        this.factory = factory;
    }

    /**
     * Builds the decorating writer around a delegate.
     */
    @FunctionalInterface
    public interface EntityEnrichingItemWriterFactory {

        /**
         * @param delegate the writer to decorate
         * @return the decorating writer
         */
        EntityEnrichingItemWriter create(ItemWriter<ReindexingEvent> delegate);
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (!AssociationWriterPostProcessor.WRITER_BEAN_NAME.equals(beanName) || !(bean instanceof ItemWriter<?> writer)
                || bean instanceof EntityEnrichingItemWriter) {
            return bean;
        }
        LOGGER.info("Indexing data lists and closures: wrapping step writer {}", writer.getClass().getSimpleName());
        return factory.getObject().create(asEventWriter(writer));
    }

    @SuppressWarnings("unchecked")
    private static ItemWriter<ReindexingEvent> asEventWriter(ItemWriter<?> writer) {
        return (ItemWriter<ReindexingEvent>) writer;
    }
}
