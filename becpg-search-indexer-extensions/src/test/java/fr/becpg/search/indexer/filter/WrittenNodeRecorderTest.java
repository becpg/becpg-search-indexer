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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.JobInstance;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.batch.infrastructure.item.Chunk;

import org.alfresco.reindexing.model.ReindexingEvent;
import org.alfresco.repo.event.v1.model.EventData;
import org.alfresco.repo.event.v1.model.EventType;
import org.alfresco.repo.event.v1.model.NodeResource;

class WrittenNodeRecorderTest {

    private static final long DB_ID = 7L;
    private static final long COMMIT_TIME = 1_700_000_000_000L;
    private static final String UUID = "uuid-7";
    private static final Duration OVERLAP = Duration.ofSeconds(30);
    private static final long WINDOW_END = 2_000_000_000_000L;

    private final WrittenNodeCache cache = new WrittenNodeCache(10);
    private final WriteOutcomeTracker outcomes = new WriteOutcomeTracker(100);

    @Test
    void remembersAWrittenNode() {
        recorder(true, false).afterWrite(chunkOf(event(EventType.NODE_CREATED)));

        assertTrue(cache.isWritten(DB_ID, COMMIT_TIME));
    }

    @Test
    void neverRemembersADelete() {
        recorder(true, false).afterWrite(chunkOf(event(EventType.NODE_DELETED)));

        assertFalse(cache.isWritten(DB_ID, COMMIT_TIME));
    }

    @Test
    void forgetsANodeWhoseBulkItemFailed() {
        outcomes.recordFailure(DB_ID, UUID);

        recorder(true, false).afterWrite(chunkOf(event(EventType.NODE_CREATED)));

        assertFalse(cache.isWritten(DB_ID, COMMIT_TIME));
    }

    @Test
    void forgetsANodeWhoseTextWasNotIndexed() {
        recorder(true, true).afterWrite(chunkOf(event(EventType.NODE_CREATED)));

        assertFalse(cache.isWritten(DB_ID, COMMIT_TIME));
    }

    @Test
    void remembersANodeWhoseTextWasIndexed() {
        outcomes.recordContentIndexed(UUID);

        recorder(true, true).afterWrite(chunkOf(event(EventType.NODE_CREATED)));

        assertTrue(cache.isWritten(DB_ID, COMMIT_TIME));
    }

    @Test
    void remembersNothingOutsideTheRecordedStep() {
        recorder(false, false).afterWrite(chunkOf(event(EventType.NODE_CREATED)));

        assertFalse(cache.isWritten(DB_ID, COMMIT_TIME));
    }

    @Test
    void dropsTheOutcomesOfAFailedChunk() {
        outcomes.recordFailure(DB_ID, UUID);
        WrittenNodeRecorder recorder = recorder(true, false);

        recorder.onWriteError(new IllegalStateException("bulk refused"), chunkOf(event(EventType.NODE_CREATED)));
        recorder.afterWrite(chunkOf(event(EventType.NODE_CREATED)));

        assertTrue(cache.isWritten(DB_ID, COMMIT_TIME));
    }

    @Test
    void forgetsEverythingWhenTheWindowIsRewound() {
        WrittenNodeRecorder recorder = recorder(true, false);
        recorder.afterStep(window(WINDOW_END - 60_000L, WINDOW_END, BatchStatus.COMPLETED));
        recorder.afterWrite(chunkOf(event(EventType.NODE_CREATED)));

        recorder.beforeStep(window(1L, WINDOW_END, BatchStatus.STARTED));

        assertFalse(cache.isWritten(DB_ID, COMMIT_TIME));
    }

    @Test
    void keepsTheCacheForTheNextOverlappingWindow() {
        WrittenNodeRecorder recorder = recorder(true, false);
        recorder.afterStep(window(WINDOW_END - 60_000L, WINDOW_END, BatchStatus.COMPLETED));
        recorder.afterWrite(chunkOf(event(EventType.NODE_CREATED)));

        recorder.beforeStep(window(WINDOW_END - OVERLAP.toMillis(), WINDOW_END + 2_000L, BatchStatus.STARTED));

        assertTrue(cache.isWritten(DB_ID, COMMIT_TIME));
    }

    @Test
    void ignoresTheEndOfAFailedWindow() {
        WrittenNodeRecorder recorder = recorder(true, false);
        recorder.afterStep(window(WINDOW_END - 60_000L, WINDOW_END - 50_000L, BatchStatus.COMPLETED));
        recorder.afterStep(window(WINDOW_END - 60_000L, WINDOW_END, BatchStatus.FAILED));
        recorder.afterWrite(chunkOf(event(EventType.NODE_CREATED)));

        recorder.beforeStep(window(WINDOW_END - 50_000L - OVERLAP.toMillis(), WINDOW_END, BatchStatus.STARTED));

        assertTrue(cache.isWritten(DB_ID, COMMIT_TIME));
    }

    private static StepExecution window(long fromTime, long toTime, BatchStatus status) {
        JobExecution jobExecution = new JobExecution(1L, new JobInstance(1L, "reindexByDate"), new JobParametersBuilder()
                .addLong(WrittenNodeRecorder.FROM_TIME_PARAMETER, fromTime)
                .addLong(WrittenNodeRecorder.TO_TIME_PARAMETER, toTime)
                .toJobParameters());
        StepExecution stepExecution = new StepExecution(1L, StepDeduplicationScope.TIME_WINDOW_STEP_NAME, jobExecution);
        stepExecution.setStatus(status);
        return stepExecution;
    }

    private WrittenNodeRecorder recorder(boolean recording, boolean contentExpected) {
        DeduplicationScope scope = mock(DeduplicationScope.class);
        when(scope.isRecording()).thenReturn(recording);
        return new WrittenNodeRecorder(cache, outcomes, scope, event -> contentExpected,
                new WindowRewindGuard(cache, OVERLAP));
    }

    private static Chunk<ReindexingEvent> chunkOf(ReindexingEvent event) {
        return new Chunk<>(List.of(event));
    }

    @SuppressWarnings("unchecked")
    private static ReindexingEvent event(EventType type) {
        NodeResource resource = NodeResource.builder().setId(UUID).build();
        EventData<NodeResource> data = mock(EventData.class);
        when(data.getResource()).thenReturn(resource);
        ReindexingEvent event = mock(ReindexingEvent.class);
        when(event.getNodeDbId()).thenReturn(DB_ID);
        when(event.getType()).thenReturn(type.getType());
        when(event.getTime()).thenReturn(ZonedDateTime.ofInstant(Instant.ofEpochMilli(COMMIT_TIME), ZoneOffset.UTC));
        when(event.getData()).thenReturn(data);
        return event;
    }
}
