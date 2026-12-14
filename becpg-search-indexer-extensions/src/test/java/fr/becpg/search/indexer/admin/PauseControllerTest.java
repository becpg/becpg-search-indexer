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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.SmartLifecycle;

import fr.becpg.search.indexer.admin.PauseController.PauseReason;

class PauseControllerTest {

    private final UpstreamIndexerBridge upstream = mock(UpstreamIndexerBridge.class);
    private final FakeScheduler scheduler = new FakeScheduler();
    private PauseController controller;

    @BeforeEach
    void setUp() {
        when(upstream.continuousService()).thenReturn(Optional.of(scheduler));
        controller = new PauseController(upstream);
    }

    @Test
    void operatorPauseAndResume() {
        controller.pause(PauseReason.OPERATOR);
        assertFalse(scheduler.isRunning());

        controller.resume(PauseReason.OPERATOR);
        assertTrue(scheduler.isRunning());
    }

    @Test
    void operatorPauseSurvivesEndOfAdminJob() {
        controller.pause(PauseReason.ADMIN_JOB);
        controller.pause(PauseReason.OPERATOR);

        controller.resume(PauseReason.ADMIN_JOB);

        assertFalse(scheduler.isRunning());
        assertTrue(controller.isHeldBy(PauseReason.OPERATOR));
    }

    @Test
    void adminJobDoesNotStartSchedulerItDidNotStop() {
        scheduler.running = false;

        controller.pause(PauseReason.ADMIN_JOB);
        controller.resume(PauseReason.ADMIN_JOB);

        assertFalse(scheduler.isRunning());
    }

    @Test
    void operatorResumeStartsStoppedScheduler() {
        scheduler.running = false;

        controller.resume(PauseReason.OPERATOR);

        assertTrue(scheduler.isRunning());
    }

    @Test
    void keepAliveTicksOnlyWhilePaused() {
        controller.keepAlive();
        verify(upstream, never()).recordMonitorActivity();

        controller.pause(PauseReason.OPERATOR);
        controller.keepAlive();
        verify(upstream, times(1)).recordMonitorActivity();
    }

    @Test
    void unsupportedWithoutScheduler() {
        when(upstream.continuousService()).thenReturn(Optional.empty());

        assertThrows(UnsupportedActionException.class, () -> controller.pause(PauseReason.OPERATOR));
    }

    private static final class FakeScheduler implements SmartLifecycle {

        private boolean running = true;

        @Override
        public void start() {
            running = true;
        }

        @Override
        public void stop() {
            running = false;
        }

        @Override
        public boolean isRunning() {
            return running;
        }
    }
}
