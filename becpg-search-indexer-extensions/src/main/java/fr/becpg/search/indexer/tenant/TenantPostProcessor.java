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

import org.alfresco.indexing.shared.ElasticsearchFieldsPostProcessor;
import org.alfresco.reindexing.model.ReindexingEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

/**
 * Decorates two upstream beans, leaving their configuration untouched: the step writer ({@value #WRITER_BEAN_NAME}) in a {@link TenantTaggingItemWriter}, and the fields post-processor ({@value #FIELDS_POST_PROCESSOR_BEAN_NAME}, injected by type into the field extractor) in a {@link TenantFieldPostProcessor}. The collaborators are looked up when the writer is created, so this post-processor does not force the early creation of the database and search engine beans.
 */
public class TenantPostProcessor implements BeanPostProcessor {

    /** Name of the upstream step writer bean. */
    public static final String WRITER_BEAN_NAME = "writer";

    /** Name of the upstream fields post-processor bean ({@code SharedBatchProcessingConfig#addTagsPostProcessor}). */
    public static final String FIELDS_POST_PROCESSOR_BEAN_NAME = "addTagsPostProcessor";

    private static final Logger LOGGER = LoggerFactory.getLogger(TenantPostProcessor.class);

    private final ObjectProvider<TenantResolver> resolver;
    private final ObjectProvider<TenantMappingRegistrar> registrar;

    /**
     * @param resolver the tenant resolver, resolved when the writer is created
     * @param registrar the mapping registrar, resolved when the writer is created
     */
    public TenantPostProcessor(ObjectProvider<TenantResolver> resolver, ObjectProvider<TenantMappingRegistrar> registrar) {
        this.resolver = resolver;
        this.registrar = registrar;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (WRITER_BEAN_NAME.equals(beanName) && bean instanceof ItemWriter<?> writer
                && !(bean instanceof TenantTaggingItemWriter)) {
            LOGGER.info("Indexing the tenant: wrapping step writer {}", writer.getClass().getSimpleName());
            return new TenantTaggingItemWriter(asEventWriter(writer), resolver.getObject(), registrar.getObject());
        }
        if (FIELDS_POST_PROCESSOR_BEAN_NAME.equals(beanName) && bean instanceof ElasticsearchFieldsPostProcessor fields
                && !(bean instanceof TenantFieldPostProcessor)) {
            return new TenantFieldPostProcessor(fields);
        }
        return bean;
    }

    @SuppressWarnings("unchecked")
    private static ItemWriter<ReindexingEvent> asEventWriter(ItemWriter<?> writer) {
        return (ItemWriter<ReindexingEvent>) writer;
    }
}
