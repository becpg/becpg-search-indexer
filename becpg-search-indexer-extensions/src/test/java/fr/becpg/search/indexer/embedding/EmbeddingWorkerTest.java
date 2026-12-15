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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class EmbeddingWorkerTest {

    private static final String INDEX = "alfresco";

    private final EmbeddingQueue queue = new EmbeddingQueue(10, 0);
    private final EmbeddingProcessor processor = mock(EmbeddingProcessor.class);
    private final KnnSupportProbe probe = mock(KnnSupportProbe.class);
    private final List<Long> pauses = new ArrayList<>();
    private final EmbeddingWorker worker = new EmbeddingWorker(queue, processor, probe, () -> INDEX,
            new EmbeddingWorker.WorkerSettings(10, 0, new RetryBackoff(3, 10, 100), pauses::add));

    @Test
    void missingKnnPluginDisablesTheVectorsWithoutTouchingTheIndex() throws Exception {
        when(probe.isKnnPluginInstalled()).thenReturn(false);
        queue.offer(List.of("u1"));

        worker.runOnce();
        worker.runOnce();

        assertThat(worker.readyState()).isEqualTo(EmbeddingWorker.ReadyState.DISABLED);
        assertThat(queue.isDisabled()).isTrue();
        assertThat(worker.backlog()).isEmpty();
        verify(processor, never()).process(anyString(), anyList());
    }

    @Test
    void indexWithoutKnnSettingDisablesTheVectors() throws Exception {
        when(probe.isKnnPluginInstalled()).thenReturn(true);
        when(probe.isKnnIndex(INDEX)).thenReturn(false);

        worker.runOnce();

        assertThat(worker.readyState()).isEqualTo(EmbeddingWorker.ReadyState.DISABLED);
    }

    @Test
    void transientFailureIsRetriedWithBackoff() throws Exception {
        ready();
        when(processor.process(INDEX, List.of("u1"))).thenThrow(new IOException("down")).thenReturn(1);
        queue.offer(List.of("u1"));

        worker.runOnce();

        assertThat(worker.writtenCount()).isEqualTo(1);
        assertThat(pauses).containsExactly(10L);
        assertThat(worker.backlog()).hasValue(0);
    }

    @Test
    void batchIsGivenUpAfterTheLastAttempt() throws Exception {
        ready();
        when(processor.process(INDEX, List.of("u1"))).thenThrow(new IOException("down"));
        queue.offer(List.of("u1"));

        worker.runOnce();

        verify(processor, times(3)).process(INDEX, List.of("u1"));
        assertThat(worker.failedCount()).isEqualTo(1);
    }

    @Test
    void refusedBatchIsNotRetried() throws Exception {
        ready();
        when(processor.process(INDEX, List.of("u1"))).thenThrow(new EmbeddingRejectedException("HTTP 400"));
        queue.offer(List.of("u1"));

        worker.runOnce();

        verify(processor, times(1)).process(INDEX, List.of("u1"));
        assertThat(worker.failedCount()).isEqualTo(1);
    }

    private void ready() throws Exception {
        when(probe.isKnnPluginInstalled()).thenReturn(true);
        when(probe.isKnnIndex(INDEX)).thenReturn(true);
        worker.runOnce();
        assertThat(worker.readyState()).isEqualTo(EmbeddingWorker.ReadyState.READY);
    }
}
