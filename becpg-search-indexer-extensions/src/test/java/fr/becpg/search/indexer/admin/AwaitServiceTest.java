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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.atMostOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.web.context.request.async.DeferredResult;

class AwaitServiceTest {

    private static final String INDEX = "alfresco";
    private static final long NOW = 1_000_000L;
    private static final long RESULT_WAIT_MS = 2_000L;
    private static final long UPSTREAM_POLLING_INTERVAL_MS = 2_000L;

    private final WatermarkReader reader = mock(WatermarkReader.class);
    private final SearchEngineProbe searchEngine = mock(SearchEngineProbe.class);
    private final StatusService statusService = mock(StatusService.class);
    private final MutableClock clock = new MutableClock(NOW);
    private AdminProperties.Await settings;
    private AwaitService service;

    @BeforeEach
    void setUp() {
        settings = new AdminProperties.Await();
        settings.setMargin(Duration.ofSeconds(2));
        settings.setMaxConcurrent(1);
        settings.setDefaultTimeout(Duration.ofSeconds(30));
        settings.setMaxTimeout(Duration.ofSeconds(60));
        service = new AwaitService(settings, new AwaitSources(reader, searchEngine, statusService, INDEX), clock);
        when(statusService.lastKnownLagSeconds()).thenReturn(OptionalLong.of(7L));
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    @Test
    void answersIndexedAndRefreshesOnceWatermarkPassed() throws Exception {
        when(reader.read()).thenReturn(Optional.of(watermark(NOW + 5_000L)));

        DeferredResult<ResponseEntity<AwaitResponse>> result = service.await(NOW, 10_000L);
        service.tick();

        ResponseEntity<AwaitResponse> response = resultOf(result);
        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getBody().indexed());
        assertTrue(response.getBody().refreshed());
        verify(searchEngine, atMostOnce()).refresh(INDEX);
    }

    @Test
    void keepsWaitingWhileWatermarkWithinMargin() throws Exception {
        when(reader.read()).thenReturn(Optional.of(watermark(NOW + 1_000L)));

        DeferredResult<ResponseEntity<AwaitResponse>> result = service.await(NOW, 10_000L);
        service.tick();

        assertFalse(result.hasResult());
        verify(searchEngine, never()).refresh(INDEX);
    }

    @Test
    void answersTimeoutWithLag() throws Exception {
        when(reader.read()).thenReturn(Optional.of(watermark(NOW - 60_000L)));

        DeferredResult<ResponseEntity<AwaitResponse>> result = service.await(NOW, 10_000L);
        clock.advance(10_000L);
        service.tick();

        ResponseEntity<AwaitResponse> response = resultOf(result);
        assertEquals(408, response.getStatusCode().value());
        assertFalse(response.getBody().indexed());
        assertEquals(7L, response.getBody().lagSeconds());
    }

    @Test
    void reportsIndexedEvenWhenRefreshFails() throws Exception {
        when(reader.read()).thenReturn(Optional.of(watermark(NOW + 5_000L)));
        doThrow(new IOException("down")).when(searchEngine).refresh(INDEX);

        DeferredResult<ResponseEntity<AwaitResponse>> result = service.await(NOW, 10_000L);
        service.tick();

        AwaitResponse body = resultOf(result).getBody();
        assertTrue(body.indexed());
        assertFalse(body.refreshed());
    }

    @Test
    void refusesBeyondConcurrencyCap() throws Exception {
        when(reader.read()).thenReturn(Optional.empty());
        service.await(NOW, 10_000L);

        DeferredResult<ResponseEntity<AwaitResponse>> second = service.await(NOW, 10_000L);

        assertEquals(429, resultOf(second).getStatusCode().value());
    }

    @Test
    void refusesInvalidCommitTimes() throws Exception {
        assertEquals(400, resultOf(service.await(0L, 10_000L)).getStatusCode().value());
        assertEquals(400, resultOf(service.await(Long.MAX_VALUE, 10_000L)).getStatusCode().value());
        assertEquals(0, service.pendingCount());
    }

    @Test
    void requestDoesNotReadOrRefreshOnItsOwn() throws Exception {
        when(reader.read()).thenReturn(Optional.of(watermark(NOW + 5_000L)));

        service.await(NOW, 10_000L);
        service.await(NOW, 10_000L);

        verify(reader, never()).read();
        verify(searchEngine, never()).refresh(INDEX);
    }

    @Test
    void waitsForTheAclTracker() throws Exception {
        AclTrackerView aclBehind = mock(AclTrackerView.class);
        when(aclBehind.isCaughtUpTo(anyLong())).thenReturn(false);
        AwaitService withAcl = new AwaitService(settings, new AwaitSources(reader, searchEngine, statusService, INDEX, aclBehind),
                clock);
        when(reader.read()).thenReturn(Optional.of(watermark(NOW + 5_000L)));
        try {
            DeferredResult<ResponseEntity<AwaitResponse>> result = withAcl.await(NOW, 10_000L);
            withAcl.tick();

            assertFalse(result.hasResult());
        } finally {
            withAcl.shutdown();
        }
    }

    @Test
    void requestsACycleOnceTheMarginHasPassed() throws Exception {
        CycleTrigger trigger = mock(CycleTrigger.class);
        AwaitService poking = new AwaitService(settings, sourcesWith(trigger), clock);
        when(reader.read()).thenReturn(Optional.empty());
        try {
            poking.await(NOW, 10_000L);
            poking.tick();
            verify(trigger, never()).poke();

            clock.advance(2_001L);
            poking.tick();
            poking.tick();

            verify(trigger, times(1)).poke();
        } finally {
            poking.shutdown();
        }
    }

    @Test
    void wakesTheAclTrackerWithTheCycle() throws Exception {
        CycleTrigger trigger = mock(CycleTrigger.class);
        AclTrackerView aclTracker = mock(AclTrackerView.class);
        AwaitService poking = new AwaitService(settings,
                new AwaitSources(reader, searchEngine, statusService, INDEX, aclTracker, trigger), clock);
        when(reader.read()).thenReturn(Optional.empty());
        try {
            poking.await(NOW, 10_000L);
            clock.advance(2_001L);
            poking.tick();

            verify(aclTracker, times(1)).requestCycle();
        } finally {
            poking.shutdown();
        }
    }

    @Test
    void answersWellBeforeTheUpstreamPollingInterval() throws Exception {
        AtomicLong cycleStart = new AtomicLong();
        CycleTrigger trigger = () -> {
            cycleStart.set(System.currentTimeMillis());
            return CycleTrigger.PokeOutcome.TRIGGERED;
        };
        settings.setMargin(Duration.ofMillis(50));
        settings.setPollInterval(Duration.ofMillis(100));
        AwaitService realTime = new AwaitService(settings, sourcesWith(trigger), Clock.systemUTC());
        when(reader.read()).thenAnswer(invocation -> Optional.of(watermark(cycleStart.get())));
        realTime.start();
        try {
            long start = System.currentTimeMillis();
            DeferredResult<ResponseEntity<AwaitResponse>> result = realTime.await(start - 100L, 10_000L);

            ResponseEntity<AwaitResponse> response = resultOf(result);

            assertTrue(response.getBody().indexed());
            assertTrue(System.currentTimeMillis() - start < UPSTREAM_POLLING_INTERVAL_MS / 2,
                    "answered after " + (System.currentTimeMillis() - start) + " ms");
        } finally {
            realTime.shutdown();
        }
    }

    @Test
    void capsAndDefaultsTimeout() {
        assertEquals(30_000L, service.effectiveTimeout(null));
        assertEquals(30_000L, service.effectiveTimeout(0L));
        assertEquals(60_000L, service.effectiveTimeout(600_000L));
        assertEquals(5_000L, service.effectiveTimeout(5_000L));
    }

    /**
     * Waits briefly for the answer, which the test thread usually gives itself through {@code tick()}.
     */
    @SuppressWarnings("unchecked")
    private static ResponseEntity<AwaitResponse> resultOf(DeferredResult<ResponseEntity<AwaitResponse>> result)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + RESULT_WAIT_MS;
        while (!result.hasResult() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10L);
        }
        assertTrue(result.hasResult());
        return (ResponseEntity<AwaitResponse>) result.getResult();
    }

    private AwaitSources sourcesWith(CycleTrigger trigger) {
        return new AwaitSources(reader, searchEngine, statusService, INDEX, AclTrackerView.NONE, trigger);
    }

    private static IndexerWatermark watermark(long anchor) {
        IndexerWatermark watermark = new IndexerWatermark();
        watermark.setLastSuccessfulToTimeEpochMs(anchor);
        return watermark;
    }
}
