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
package fr.becpg.search.indexer.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.SmartLifecycle;

import fr.becpg.search.indexer.acl.AclTrackingStatus;

class StatusServiceTest {

    private static final long NOW = 1_700_000_000_000L;
    private static final IndexNames INDICES = new IndexNames("alfresco", "state", "dlq");

    private final WatermarkReader reader = mock(WatermarkReader.class);
    private final SearchEngineProbe searchEngine = mock(SearchEngineProbe.class);
    private final RepositoryDatabaseProbe database = mock(RepositoryDatabaseProbe.class);
    private final UpstreamIndexerBridge upstream = mock(UpstreamIndexerBridge.class);
    private final AdminJobRunner jobRunner = mock(AdminJobRunner.class);
    private final SmartLifecycle scheduler = mock(SmartLifecycle.class);
    private final MutableClock clock = new MutableClock(NOW);
    private StatusService service;

    @BeforeEach
    void setUp() throws IOException {
        AdminProperties properties = new AdminProperties();
        properties.setInstanceId("inst1");
        properties.setStatusCacheTtl(Duration.ofSeconds(2));
        service = new StatusService(properties, INDICES,
                new StatusSources(reader, searchEngine, database, upstream, jobRunner), clock);

        IndexerWatermark watermark = new IndexerWatermark();
        watermark.setLastSuccessfulToTimeEpochMs(NOW - 10_000L);
        watermark.setLastRunStatus(LastCycle.COMPLETED);
        when(reader.read()).thenReturn(Optional.of(watermark));
        when(database.maxCommitTime()).thenReturn(OptionalLong.of(NOW - 4_000L));
        when(database.countTransactionsAfter(NOW - 10_000L)).thenReturn(3L);
        when(searchEngine.countDocuments("alfresco")).thenReturn(100L);
        when(searchEngine.countDocuments("dlq")).thenReturn(2L);
        when(searchEngine.storeSizeBytes("alfresco")).thenReturn(OptionalLong.of(4_096L));
        when(searchEngine.clusterHealth()).thenReturn("green");
        when(jobRunner.currentJob()).thenReturn(Optional.empty());
        when(scheduler.isRunning()).thenReturn(true);
        when(upstream.continuousService()).thenReturn(Optional.of(scheduler));
        HealthIndicator monitor = () -> Health.up().withDetail("state", "progressing").build();
        when(upstream.monitor()).thenReturn(Optional.of(monitor));
    }

    @Test
    void collectsEveryFigure() {
        InstanceStatus status = service.currentStatus().instances().get(0);

        assertEquals("inst1", status.id());
        assertEquals(IndexerStateResolver.RUNNING, status.state());
        assertEquals(6L, status.lagSeconds());
        assertEquals(3L, status.approxTransactionsRemaining());
        assertEquals(100L, status.nodesInIndex());
        assertEquals(2L, status.deadLetterSize());
        assertEquals(4_096L, status.storeSizeBytes());
        assertEquals("green", status.clusterHealth());
        assertTrue(status.errors().isEmpty());
        assertEquals(OptionalLong.of(6L), service.lastKnownLagSeconds());
    }

    @Test
    void keepsGoingWhenOpenSearchIsDown() throws IOException {
        when(searchEngine.countDocuments("alfresco")).thenThrow(new IOException("connection refused"));

        InstanceStatus status = service.currentStatus().instances().get(0);

        assertNull(status.nodesInIndex());
        assertEquals(2L, status.deadLetterSize());
        assertEquals("node index: unavailable (IOException)", status.lastError());
    }

    @Test
    void cachesWithinTtl() throws IOException {
        CellStatus first = service.currentStatus();
        clock.advance(1_000L);
        assertSame(first, service.currentStatus());

        clock.advance(1_000L);
        service.currentStatus();
        verify(reader, times(2)).read();
    }

    @Test
    void neverExposesTheRawProbeMessage() throws IOException {
        when(database.maxCommitTime()).thenThrow(new IllegalStateException("Access denied for user 'alfresco'@'10.0.0.1'"));

        InstanceStatus status = service.currentStatus().instances().get(0);

        assertEquals(List.of("database: unavailable (IllegalStateException)"), status.errors());
    }

    @Test
    void lagIsReadWithoutWaitingForACollection() throws Exception {
        service.currentStatus();
        clock.advance(5_000L);
        CountDownLatch probing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(reader.read()).thenAnswer(invocation -> {
            probing.countDown();
            release.await(5, TimeUnit.SECONDS);
            return Optional.empty();
        });
        Thread collector = new Thread(service::currentStatus);
        collector.start();
        try {
            assertTrue(probing.await(5, TimeUnit.SECONDS));

            assertEquals(OptionalLong.of(6L), service.lastKnownLagSeconds());
            assertEquals(IndexerStateResolver.RUNNING, service.currentStatus().instances().get(0).state());
        } finally {
            release.countDown();
            collector.join(5_000L);
        }
    }

    @Test
    void failingAclTrackerIsReported() {
        AclTrackerView acl = mock(AclTrackerView.class);
        when(acl.status()).thenReturn(Optional.of(new AclTrackingStatus(true, NOW - 30_000L, 0L, 0L, "FAILED", 0L, 0L, 3,
                "secret detail", NOW, 0L)));
        AdminProperties properties = new AdminProperties();
        properties.setInstanceId("inst1");
        StatusService withAcl = new StatusService(properties, INDICES,
                new StatusSources(reader, searchEngine, database, upstream, jobRunner, acl), clock);

        InstanceStatus status = withAcl.currentStatus().instances().get(0);

        assertEquals(IndexerStateResolver.FAILING, status.state());
        assertEquals(30L, status.aclBacklog());
        assertEquals(List.of("acl tracker: 3 failed cycles in a row"), status.errors());
    }

    @Test
    void reportsTheEmbeddingBacklogOnlyWhenTheVectorsRun() {
        AdminProperties properties = new AdminProperties();
        properties.setInstanceId("inst1");
        StatusService withEmbedding = new StatusService(properties, INDICES, new StatusSources(reader, searchEngine, database,
                upstream, jobRunner, AclTrackerView.NONE, () -> OptionalLong.of(42L)), clock);

        assertEquals(42L, withEmbedding.currentStatus().instances().get(0).embeddingBacklog());
        assertNull(service.currentStatus().instances().get(0).embeddingBacklog());
    }

    @Test
    void reportsTheClosureBacklogOnlyWhenTheClosuresRun() {
        AdminProperties properties = new AdminProperties();
        properties.setInstanceId("inst1");
        StatusService withClosures = new StatusService(properties, INDICES, new StatusSources(reader, searchEngine, database,
                upstream, jobRunner, AclTrackerView.NONE, EmbeddingBacklogView.NONE, () -> OptionalLong.of(90_000L)), clock);

        assertEquals(90_000L, withClosures.currentStatus().instances().get(0).closureBacklog());
        assertNull(service.currentStatus().instances().get(0).closureBacklog());
    }

    @Test
    void unreadableClosureBacklogIsAProbeError() {
        AdminProperties properties = new AdminProperties();
        properties.setInstanceId("inst1");
        ClosureBacklogView failing = () -> {
            throw new IOException("down");
        };
        StatusService withClosures = new StatusService(properties, INDICES, new StatusSources(reader, searchEngine, database,
                upstream, jobRunner, AclTrackerView.NONE, EmbeddingBacklogView.NONE, failing), clock);

        InstanceStatus status = withClosures.currentStatus().instances().get(0);

        assertNull(status.closureBacklog());
        assertEquals(List.of("closure backlog: unavailable (IOException)"), status.errors());
    }

    @Test
    void reportsPausingWhileTheLastWindowRuns() {
        when(scheduler.isRunning()).thenReturn(false);
        when(upstream.isWindowRunning()).thenReturn(true);

        assertEquals(IndexerStateResolver.PAUSING, service.currentStatus().instances().get(0).state());
    }

    @Test
    void reportsPausedScheduler() {
        when(scheduler.isRunning()).thenReturn(false);

        assertEquals(IndexerStateResolver.PAUSED, service.currentStatus().instances().get(0).state());
    }
}
