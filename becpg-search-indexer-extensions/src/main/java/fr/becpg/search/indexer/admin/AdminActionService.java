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
package fr.becpg.search.indexer.admin;

import java.time.Clock;
import java.util.List;

import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.http.HttpStatus;

import fr.becpg.search.indexer.filter.DeduplicationScope;

/**
 * Runs the operator actions of {@code POST /becpg/api/v1/actions} and writes the audit line of each one.
 * <p>
 * Only actions the upstream application can actually perform are exposed:
 * <ul>
 * <li>{@value #PAUSE} / {@value #RESUME}: stop and restart {@code ContinuousReindexingService} through its lifecycle;</li>
 * <li>{@value #REINDEX_FROM}: run the upstream {@code reindexByDate} job from {@code fromTime} to now, while the scheduler is paused. The watermark is left untouched: rewinding it would race the scheduler's optimistic concurrency guard and be clipped by {@code maxGapAge}. Every node of the range is written again, even when its state is already indexed ({@link DeduplicationScope#FORCE_REWRITE_PARAMETER});</li>
 * <li>{@value #REPLAY_DLQ}: run the upstream {@code reindexDlq} drain job, while the scheduler is paused.</li>
 * </ul>
 * Any other action answers 501.
 */
public class AdminActionService {

    /** Pauses the continuous scheduler. */
    public static final String PAUSE = "pause";

    /** Resumes the continuous scheduler. */
    public static final String RESUME = "resume";

    /** Reindexes every node committed since {@code fromTime}. */
    public static final String REINDEX_FROM = "reindex-from";

    /** Drains the dead-letter index. */
    public static final String REPLAY_DLQ = "replay-dlq";

    /** Queues every entity document for its vector (entities indexed before the vectors were enabled). */
    public static final String EMBED_BACKFILL = "embed-backfill";

    /** Every supported action. */
    public static final List<String> SUPPORTED_ACTIONS = List.of(PAUSE, RESUME, REINDEX_FROM, REPLAY_DLQ, EMBED_BACKFILL);

    static final String PARAM_FROM_TIME = "fromTime";
    static final String PARAM_TO_TIME = "toTime";
    static final String PARAM_RUN_ID = "run.id";

    private static final String MISSING_ACTION = "Missing action";
    private static final String UNSUPPORTED_ACTION = "Unsupported action; supported: ";
    private static final String INVALID_FROM_TIME = "fromTime must be an epoch millisecond value in the past";
    private static final String PAUSED = "Continuous reindexing paused";
    private static final String RESUMED = "Continuous reindexing resumed";
    private static final String RESUME_DEFERRED = "Operator pause released; reindexing resumes when the admin job ends";
    private static final String JOB_SUBMITTED = "Job submitted";
    private static final String LIST_SEPARATOR = ", ";
    private static final String BACKFILL_STARTED = "Embedding backfill started";
    private static final String BACKFILL_RUNNING = "An embedding backfill is already running";

    private final PauseController pauseController;
    private final AdminJobRunner jobRunner;
    private final AdminAuditLog auditLog;
    private final Clock clock;
    private final EmbeddingBackfillTrigger backfillTrigger;

    /**
     * Creates the service of an indexer without entity vectors.
     *
     * @param pauseController the scheduler pause control
     * @param jobRunner the admin job runner
     * @param auditLog the audit log
     * @param clock the clock
     */
    public AdminActionService(PauseController pauseController, AdminJobRunner jobRunner, AdminAuditLog auditLog,
            Clock clock) {
        this(pauseController, jobRunner, auditLog, clock, EmbeddingBackfillTrigger.NONE);
    }

    /**
     * Creates the service.
     *
     * @param pauseController the scheduler pause control
     * @param jobRunner the admin job runner
     * @param auditLog the audit log
     * @param clock the clock
     * @param backfillTrigger starts the embedding backfill
     */
    public AdminActionService(PauseController pauseController, AdminJobRunner jobRunner, AdminAuditLog auditLog,
            Clock clock, EmbeddingBackfillTrigger backfillTrigger) {
        this.pauseController = pauseController;
        this.jobRunner = jobRunner;
        this.auditLog = auditLog;
        this.clock = clock;
        this.backfillTrigger = backfillTrigger;
    }

    /**
     * Runs an action and records it in the audit log.
     *
     * @param request the action
     * @param principal the caller
     * @return the outcome, carrying the HTTP status to answer
     */
    public ActionOutcome execute(ActionRequest request, AdminPrincipal principal) {
        ActionOutcome outcome = dispatch(request);
        auditLog.record(principal, request, outcome);
        return outcome;
    }

    private ActionOutcome dispatch(ActionRequest request) {
        String action = request.action();
        if (action == null || action.isBlank()) {
            return ActionOutcome.of(HttpStatus.BAD_REQUEST.value(), action, MISSING_ACTION);
        }
        try {
            return switch (action) {
                case PAUSE -> pause();
                case RESUME -> resume();
                case REINDEX_FROM -> reindexFrom(request.fromTime());
                case REPLAY_DLQ -> submit(REPLAY_DLQ, UpstreamIndexerBridge.REINDEX_DLQ_JOB_BEAN, runParameters().toJobParameters());
                case EMBED_BACKFILL -> backfillTrigger.start()
                        ? ActionOutcome.of(HttpStatus.ACCEPTED.value(), EMBED_BACKFILL, BACKFILL_STARTED)
                        : ActionOutcome.of(HttpStatus.CONFLICT.value(), EMBED_BACKFILL, BACKFILL_RUNNING);
                default -> ActionOutcome.of(HttpStatus.NOT_IMPLEMENTED.value(), action,
                        UNSUPPORTED_ACTION + String.join(LIST_SEPARATOR, SUPPORTED_ACTIONS));
            };
        } catch (UnsupportedActionException e) {
            return ActionOutcome.of(HttpStatus.NOT_IMPLEMENTED.value(), action, e.getMessage());
        } catch (AdminJobBusyException e) {
            return ActionOutcome.of(HttpStatus.CONFLICT.value(), action, e.getMessage());
        }
    }

    private ActionOutcome pause() {
        pauseController.pause(PauseController.PauseReason.OPERATOR);
        return ActionOutcome.of(HttpStatus.OK.value(), PAUSE, PAUSED);
    }

    private ActionOutcome resume() {
        pauseController.resume(PauseController.PauseReason.OPERATOR);
        boolean jobHolds = pauseController.isHeldBy(PauseController.PauseReason.ADMIN_JOB);
        return ActionOutcome.of(HttpStatus.OK.value(), RESUME, jobHolds ? RESUME_DEFERRED : RESUMED);
    }

    private ActionOutcome reindexFrom(Long fromTime) {
        long now = clock.millis();
        if (fromTime == null || fromTime <= 0 || fromTime >= now) {
            return ActionOutcome.of(HttpStatus.BAD_REQUEST.value(), REINDEX_FROM, INVALID_FROM_TIME);
        }
        JobParameters parameters = runParameters()
                .addLong(PARAM_FROM_TIME, fromTime)
                .addLong(PARAM_TO_TIME, now)
                .addString(DeduplicationScope.FORCE_REWRITE_PARAMETER, Boolean.TRUE.toString())
                .toJobParameters();
        return submit(REINDEX_FROM, UpstreamIndexerBridge.REINDEX_BY_DATE_JOB_BEAN, parameters);
    }

    private ActionOutcome submit(String action, String jobBean, JobParameters parameters) {
        AdminJobState job = jobRunner.submit(new AdminJobRunner.AdminJobRequest(action, jobBean, parameters));
        return new ActionOutcome(HttpStatus.ACCEPTED.value(), action, JOB_SUBMITTED, job);
    }

    private JobParametersBuilder runParameters() {
        return new JobParametersBuilder().addLong(PARAM_RUN_ID, clock.millis());
    }
}
