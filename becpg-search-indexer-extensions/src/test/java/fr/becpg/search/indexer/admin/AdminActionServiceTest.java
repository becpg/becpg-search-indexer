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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import fr.becpg.search.indexer.admin.PauseController.PauseReason;
import fr.becpg.search.indexer.filter.DeduplicationScope;

class AdminActionServiceTest {

    private static final long NOW = 1_700_000_000_000L;
    private static final AdminPrincipal ADMIN = new AdminPrincipal("admin", AdminRole.ADMIN);

    private final PauseController pauseController = mock(PauseController.class);
    private final AdminJobRunner jobRunner = mock(AdminJobRunner.class);
    private final AdminAuditLog auditLog = mock(AdminAuditLog.class);
    private final AdminActionService service =
            new AdminActionService(pauseController, jobRunner, auditLog, new MutableClock(NOW));

    @Test
    void pausesAndAudits() {
        ActionRequest request = new ActionRequest(AdminActionService.PAUSE, null);

        ActionOutcome outcome = service.execute(request, ADMIN);

        assertEquals(200, outcome.httpStatus());
        verify(pauseController).pause(PauseReason.OPERATOR);
        verify(auditLog).record(ADMIN, request, outcome);
    }

    @Test
    void resumeReportsDeferralWhileJobRuns() {
        when(pauseController.isHeldBy(PauseReason.ADMIN_JOB)).thenReturn(true);

        ActionOutcome outcome = service.execute(new ActionRequest(AdminActionService.RESUME, null), ADMIN);

        assertEquals(200, outcome.httpStatus());
        verify(pauseController).resume(PauseReason.OPERATOR);
        assertEquals(true, outcome.message().contains("admin job"));
    }

    @Test
    void reindexFromSubmitsWindowJobUpToNow() {
        AdminJobState queued = new AdminJobState(AdminActionService.REINDEX_FROM, AdminJobState.RUNNING, NOW, null, "Queued");
        when(jobRunner.submit(any())).thenReturn(queued);

        ActionOutcome outcome = service.execute(new ActionRequest(AdminActionService.REINDEX_FROM, NOW - 3_600_000L), ADMIN);

        ArgumentCaptor<AdminJobRunner.AdminJobRequest> captor = ArgumentCaptor.forClass(AdminJobRunner.AdminJobRequest.class);
        verify(jobRunner).submit(captor.capture());
        assertEquals(202, outcome.httpStatus());
        assertEquals(UpstreamIndexerBridge.REINDEX_BY_DATE_JOB_BEAN, captor.getValue().jobBean());
        assertEquals(NOW - 3_600_000L, captor.getValue().parameters().getLong(AdminActionService.PARAM_FROM_TIME));
        assertEquals(NOW, captor.getValue().parameters().getLong(AdminActionService.PARAM_TO_TIME));
    }

    @Test
    void reindexFromForcesTheRewriteOfAlreadyIndexedNodes() {
        when(jobRunner.submit(any())).thenReturn(new AdminJobState(AdminActionService.REINDEX_FROM, AdminJobState.RUNNING,
                NOW, null, "Queued"));

        service.execute(new ActionRequest(AdminActionService.REINDEX_FROM, NOW - 3_600_000L), ADMIN);

        ArgumentCaptor<AdminJobRunner.AdminJobRequest> captor = ArgumentCaptor.forClass(AdminJobRunner.AdminJobRequest.class);
        verify(jobRunner).submit(captor.capture());
        assertEquals("true", captor.getValue().parameters().getString(DeduplicationScope.FORCE_REWRITE_PARAMETER));
    }

    @Test
    void reindexFromRejectsMissingOrFutureTime() {
        assertEquals(400, service.execute(new ActionRequest(AdminActionService.REINDEX_FROM, null), ADMIN).httpStatus());
        assertEquals(400, service.execute(new ActionRequest(AdminActionService.REINDEX_FROM, NOW + 1L), ADMIN).httpStatus());
        verify(jobRunner, never()).submit(any());
    }

    @Test
    void replayDlqSubmitsDrainJob() {
        service.execute(new ActionRequest(AdminActionService.REPLAY_DLQ, null), ADMIN);

        ArgumentCaptor<AdminJobRunner.AdminJobRequest> captor = ArgumentCaptor.forClass(AdminJobRunner.AdminJobRequest.class);
        verify(jobRunner).submit(captor.capture());
        assertEquals(UpstreamIndexerBridge.REINDEX_DLQ_JOB_BEAN, captor.getValue().jobBean());
    }

    @Test
    void unknownActionIsNotImplemented() {
        assertEquals(501, service.execute(new ActionRequest("purge-index", null), ADMIN).httpStatus());
    }

    @Test
    void blankActionIsBadRequest() {
        assertEquals(400, service.execute(new ActionRequest(" ", null), ADMIN).httpStatus());
    }

    @Test
    void missingUpstreamBeanIsNotImplemented() {
        doThrow(new UnsupportedActionException("one-shot")).when(pauseController).pause(eq(PauseReason.OPERATOR));

        assertEquals(501, service.execute(new ActionRequest(AdminActionService.PAUSE, null), ADMIN).httpStatus());
    }

    @Test
    void busyRunnerIsConflict() {
        when(jobRunner.submit(any())).thenThrow(new AdminJobBusyException("busy"));

        assertEquals(409, service.execute(new ActionRequest(AdminActionService.REPLAY_DLQ, null), ADMIN).httpStatus());
    }

    @Test
    void embedBackfillIsNotImplementedWithoutVectors() {
        ActionOutcome outcome = service.execute(new ActionRequest(AdminActionService.EMBED_BACKFILL, null), ADMIN);

        assertEquals(501, outcome.httpStatus());
    }

    @Test
    void embedBackfillStartsOnceAtATime() {
        boolean[] running = {false};
        AdminActionService withVectors = new AdminActionService(pauseController, jobRunner, auditLog, new MutableClock(NOW), () -> {
            boolean started = !running[0];
            running[0] = true;
            return started;
        });

        assertEquals(202, withVectors.execute(new ActionRequest(AdminActionService.EMBED_BACKFILL, null), ADMIN).httpStatus());
        assertEquals(409, withVectors.execute(new ActionRequest(AdminActionService.EMBED_BACKFILL, null), ADMIN).httpStatus());
    }
}
