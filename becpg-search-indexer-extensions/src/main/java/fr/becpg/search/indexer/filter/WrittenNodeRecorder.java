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

import java.util.function.Predicate;

import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.listener.ItemWriteListener;
import org.springframework.batch.core.listener.StepExecutionListener;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.batch.infrastructure.item.Chunk;

import org.alfresco.reindexing.model.ReindexingEvent;
import org.alfresco.repo.event.v1.model.EventType;
import org.alfresco.repo.event.v1.model.NodeResource;

/**
 * Fills the {@link WrittenNodeCache} once a chunk of the time window step has been written, so that a chunk that failed is read and written again by the next cycle.
 * <p>
 * A write listener rather than a writer decorator: Spring Batch calls {@link #afterWrite} only after the whole composite writer returned, and the upstream step attaches every {@link ItemWriteListener} bean to its time window step. A node is remembered only when the search engine accepted all its bulk items and, when its content had to be transformed, its text was indexed; deletes are never remembered, so {@link DuplicateWriteFilter} can never drop one.
 * <p>
 * The step registers the listener against every listener interface it implements, so it also sees the start and end of each time window and lets the {@link WindowRewindGuard} clear the cache when the watermark was rewound.
 */
public class WrittenNodeRecorder implements ItemWriteListener<ReindexingEvent>, StepExecutionListener {

    /** Job parameter carrying the start of the time window, set by the continuous service. */
    public static final String FROM_TIME_PARAMETER = "fromTime";

    /** Job parameter carrying the end of the time window, set by the continuous service. */
    public static final String TO_TIME_PARAMETER = "toTime";

    private final WrittenNodeCache cache;
    private final WriteOutcomeTracker outcomes;
    private final DeduplicationScope scope;
    private final Predicate<ReindexingEvent> contentExpected;
    private final WindowRewindGuard rewindGuard;

    /**
     * @param cache the nodes already written
     * @param outcomes the per node outcomes reported by the writers
     * @param scope tells whether the current step is recorded
     * @param contentExpected tells whether the content writer had to index the text of an event
     * @param rewindGuard clears the cache when a window is rewound
     */
    public WrittenNodeRecorder(WrittenNodeCache cache, WriteOutcomeTracker outcomes, DeduplicationScope scope,
            Predicate<ReindexingEvent> contentExpected, WindowRewindGuard rewindGuard) {
        this.cache = cache;
        this.outcomes = outcomes;
        this.scope = scope;
        this.contentExpected = contentExpected;
        this.rewindGuard = rewindGuard;
    }

    @Override
    public void beforeStep(StepExecution stepExecution) {
        Long fromTime = windowBound(stepExecution, FROM_TIME_PARAMETER);
        if (fromTime != null) {
            rewindGuard.onWindowStart(fromTime);
        }
    }

    @Override
    public ExitStatus afterStep(StepExecution stepExecution) {
        Long toTime = windowBound(stepExecution, TO_TIME_PARAMETER);
        if (toTime != null && stepExecution.getStatus() == BatchStatus.COMPLETED) {
            rewindGuard.onWindowCompleted(toTime);
        }
        return null;
    }

    @Override
    public void afterWrite(Chunk<? extends ReindexingEvent> items) {
        boolean recording = scope.isRecording();
        for (ReindexingEvent event : items) {
            if (event == null) {
                continue;
            }
            boolean succeeded = outcomes.consume(writtenNode(event));
            if (recording && succeeded && isRecordable(event)) {
                cache.recordWritten(event.getNodeDbId(), event.getTime().toInstant().toEpochMilli());
            }
        }
    }

    @Override
    public void onWriteError(Exception exception, Chunk<? extends ReindexingEvent> items) {
        for (ReindexingEvent event : items) {
            if (event != null) {
                outcomes.discard(writtenNode(event));
            }
        }
    }

    private WriteOutcomeTracker.WrittenNode writtenNode(ReindexingEvent event) {
        return new WriteOutcomeTracker.WrittenNode(event.getNodeDbId(), nodeRef(event), contentExpected.test(event));
    }

    private static Long windowBound(StepExecution stepExecution, String parameter) {
        if (!StepDeduplicationScope.TIME_WINDOW_STEP_NAME.equals(stepExecution.getStepName())) {
            return null;
        }
        JobParameters parameters = stepExecution.getJobExecution().getJobParameters();
        return parameters.getLong(parameter);
    }

    private static boolean isRecordable(ReindexingEvent event) {
        return event.getNodeDbId() != null && event.getTime() != null
                && !EventType.NODE_DELETED.getType().equals(event.getType());
    }

    private static String nodeRef(ReindexingEvent event) {
        if (event.getData() == null) {
            return null;
        }
        NodeResource resource = event.getData().getResource();
        return resource == null ? null : resource.getId();
    }
}
