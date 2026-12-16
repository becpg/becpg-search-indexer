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
package fr.becpg.search.indexer.assoc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

import org.alfresco.reindexing.model.ReindexingEvent;

/**
 * Wraps the upstream step writer, the bean named {@value #WRITER_BEAN_NAME} built by {@code BatchIndexingBatchConfig#writer}, in an {@link AssociationEnrichingItemWriter}.
 * <p>
 * Decorating the bean keeps the upstream configuration untouched: the steps still inject {@code ItemWriter<ReindexingEvent>} by type, and the writer selection (merged, metadata + path, content) stays in {@code ReindexWriterComposer}. The collaborators are looked up lazily, when the writer is created, so this post-processor does not force the early creation of the database and search engine beans.
 */
public class AssociationWriterPostProcessor implements BeanPostProcessor {

    /** Name of the upstream step writer bean. */
    public static final String WRITER_BEAN_NAME = "writer";

    private static final Logger LOGGER = LoggerFactory.getLogger(AssociationWriterPostProcessor.class);

    private final ObjectProvider<AssociationEnricher> enricher;
    private final ObjectProvider<StaleAssociationCleaner> cleaner;

    /**
     * @param enricher the association enricher, resolved when the writer is created
     * @param cleaner the stale field remover, resolved when the writer is created
     */
    public AssociationWriterPostProcessor(ObjectProvider<AssociationEnricher> enricher,
            ObjectProvider<StaleAssociationCleaner> cleaner) {
        this.enricher = enricher;
        this.cleaner = cleaner;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (!WRITER_BEAN_NAME.equals(beanName) || !(bean instanceof ItemWriter<?> writer)
                || bean instanceof AssociationEnrichingItemWriter) {
            return bean;
        }
        LOGGER.info("Indexing peer associations: wrapping step writer {}", writer.getClass().getSimpleName());
        return new AssociationEnrichingItemWriter(asEventWriter(writer), enricher.getObject(), cleaner.getObject());
    }

    @SuppressWarnings("unchecked")
    private static ItemWriter<ReindexingEvent> asEventWriter(ItemWriter<?> writer) {
        return (ItemWriter<ReindexingEvent>) writer;
    }
}
