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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.beans.factory.ObjectProvider;

import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.reindexing.model.ReindexingEvent;

import fr.becpg.search.indexer.closure.CascadeBudget;

class DecorationPostProcessorsTest {

    private final ChangedLineRecorder recorder = new ChangedLineRecorder(List.of("bcpg:nutList"), () -> uri -> "bcpg");

    @Test
    void wrapsOnlyTheProcessorChain() {
        LineRecordingPostProcessor postProcessor = new LineRecordingPostProcessor(provider(recorder));
        ItemProcessor<AlfrescoNode, ReindexingEvent> chain = node -> null;

        Object wrapped = postProcessor.postProcessAfterInitialization(chain, "processors");

        assertThat(wrapped).isInstanceOf(LineRecordingItemProcessor.class);
        assertThat(postProcessor.postProcessAfterInitialization(wrapped, "processors")).isSameAs(wrapped);
        assertThat(postProcessor.postProcessAfterInitialization(chain, "other")).isSameAs(chain);
    }

    @Test
    void recordsTheLineThenRunsTheChain() throws Exception {
        @SuppressWarnings("unchecked")
        ItemProcessor<AlfrescoNode, ReindexingEvent> chain = mock(ItemProcessor.class);
        AlfrescoNode line = ChangedLineRecorderTest.node(9L, "http://www.bcpg.fr/model/becpg/1.0", "nutList");

        new LineRecordingItemProcessor(recorder, chain).process(line);

        verify(chain).process(line);
        assertThat(recorder.drain()).containsExactly(9L);
    }

    @Test
    void wrapsOnlyTheStepWriterAndOnlyOnce() {
        EntityEnrichment enrichment = mock(EntityEnrichment.class);
        EntityWriterPostProcessor postProcessor = new EntityWriterPostProcessor(provider(
                delegate -> new EntityEnrichingItemWriter(delegate, enrichment, recorder, new CascadeBudget(1))));
        ItemWriter<ReindexingEvent> writer = chunk -> {
        };

        Object wrapped = postProcessor.postProcessAfterInitialization(writer, "writer");

        assertThat(wrapped).isInstanceOf(EntityEnrichingItemWriter.class);
        assertThat(postProcessor.postProcessAfterInitialization(wrapped, "writer")).isSameAs(wrapped);
        assertThat(postProcessor.postProcessAfterInitialization(writer, "processors")).isSameAs(writer);
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(value);
        return provider;
    }
}
