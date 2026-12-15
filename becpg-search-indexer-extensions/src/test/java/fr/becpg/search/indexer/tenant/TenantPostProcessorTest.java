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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.alfresco.indexing.shared.ElasticsearchFieldsPostProcessor;
import org.alfresco.reindexing.model.ReindexingEvent;
import org.junit.jupiter.api.Test;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.beans.factory.ObjectProvider;

class TenantPostProcessorTest {

    @SuppressWarnings("unchecked")
    private final TenantPostProcessor postProcessor = new TenantPostProcessor(mock(ObjectProvider.class),
            mock(ObjectProvider.class));

    @Test
    void wrapsTheWriterAndTheFieldsPostProcessorOnce() {
        ItemWriter<ReindexingEvent> writer = chunk -> {
        };
        ElasticsearchFieldsPostProcessor fields = encoded -> {
        };

        Object wrappedWriter = postProcessor.postProcessAfterInitialization(writer, TenantPostProcessor.WRITER_BEAN_NAME);
        Object wrappedFields = postProcessor.postProcessAfterInitialization(fields,
                TenantPostProcessor.FIELDS_POST_PROCESSOR_BEAN_NAME);

        assertThat(wrappedWriter).isInstanceOf(TenantTaggingItemWriter.class);
        assertThat(wrappedFields).isInstanceOf(TenantFieldPostProcessor.class);
        assertThat(postProcessor.postProcessAfterInitialization(wrappedWriter, TenantPostProcessor.WRITER_BEAN_NAME))
                .isSameAs(wrappedWriter);
    }

    @Test
    void leavesTheOtherBeansAlone() {
        ItemWriter<ReindexingEvent> writer = chunk -> {
        };

        assertThat(postProcessor.postProcessAfterInitialization(writer, "otherWriter")).isSameAs(writer);
    }
}
