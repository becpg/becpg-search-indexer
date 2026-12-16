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

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.locks.ReentrantLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.SmartLifecycle;

import fr.becpg.search.indexer.acl.AclTrackingStatus;

/**
 * Collects and caches the status of the indexed instance.
 * <p>
 * Each figure is read independently: a failing probe (OpenSearch or database unreachable) leaves its field {@code null} and adds a generic entry to {@code errors} (source and exception class, never the raw message, which can name hosts, schemas and users) instead of failing the whole status; the full failure is logged. The result is cached for {@code becpg.admin.status-cache-ttl} so that the UI and the monitors polling together do not multiply the queries.
 * <p>
 * Only one thread collects at a time, outside any monitor: while it does, the other callers get the previous snapshot (only the very first callers wait), and {@link #lastKnownLagSeconds()} never blocks, so a slow probe cannot stall the await scheduler or the servlet threads.
 * <p>
 * The ACL change tracker is part of the status: its lag is reported as {@code aclBacklog}, and a tracker that fails or stopped turns a running state into {@code failing}. The entity documents waiting for their vector are reported as {@code embeddingBacklog}, the entities waiting in the closure backlog as {@code closureBacklog}.
 */
public class StatusService {

    private static final Logger LOGGER = LoggerFactory.getLogger(StatusService.class);
    private static final Duration LAG_HISTORY_WINDOW = Duration.ofMinutes(10);
    private static final String MONITOR_STATE_DETAIL = "state";
    private static final String SOURCE_WATERMARK = "watermark";
    private static final String SOURCE_DATABASE = "database";
    private static final String SOURCE_NODE_INDEX = "node index";
    private static final String SOURCE_DEAD_LETTER = "dead-letter index";
    private static final String SOURCE_STORE_SIZE = "store size";
    private static final String SOURCE_CLUSTER = "cluster health";
    private static final String SOURCE_SCHEDULER = "scheduler";
    private static final String SOURCE_ACL = "acl tracker";
    private static final String SOURCE_EMBEDDING = "embedding worker";
    private static final String SOURCE_CLOSURES = "closure backlog";
    private static final String SOURCE_SEPARATOR = ": ";
    private static final String UNAVAILABLE = "unavailable (";
    private static final String UNAVAILABLE_END = ")";
    private static final String ACL_FAILING = " failed cycles in a row";
    private static final String ACL_STOPPED = "stopped";
    private static final long MILLIS_PER_SECOND = 1000L;

    private final AdminProperties properties;
    private final IndexNames indexNames;
    private final StatusSources sources;
    private final Clock clock;
    private final LagHistory lagHistory = new LagHistory(LAG_HISTORY_WINDOW);
    private final ReentrantLock collectLock = new ReentrantLock();
    private volatile CachedStatus cached;

    /**
     * Creates the service.
     *
     * @param properties the admin settings
     * @param indexNames the index names
     * @param sources the probes
     * @param clock the clock
     */
    public StatusService(AdminProperties properties, IndexNames indexNames, StatusSources sources, Clock clock) {
        this.properties = properties;
        this.indexNames = indexNames;
        this.sources = sources;
        this.clock = clock;
    }

    /**
     * Returns the status of every instance, collected at most once per cache period.
     *
     * @return the cell status
     */
    public CellStatus currentStatus() {
        CachedStatus snapshot = cached;
        if (snapshot != null && !snapshot.isExpired(clock.instant(), properties.getStatusCacheTtl())) {
            return snapshot.status();
        }
        if (snapshot != null && !collectLock.tryLock()) {
            return snapshot.status();
        }
        if (snapshot == null) {
            collectLock.lock();
        }
        try {
            return refresh().status();
        } finally {
            collectLock.unlock();
        }
    }

    /**
     * Returns the lag of the last collected status without querying anything.
     *
     * @return the lag in seconds, or empty when unknown
     */
    public OptionalLong lastKnownLagSeconds() {
        CachedStatus snapshot = cached;
        if (snapshot == null || snapshot.lagSeconds() == null) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(snapshot.lagSeconds());
    }

    /**
     * Collects a new snapshot unless another thread did while this one waited for the lock. Called with the lock held.
     *
     * @return the fresh snapshot
     */
    private CachedStatus refresh() {
        Instant now = clock.instant();
        CachedStatus snapshot = cached;
        if (snapshot != null && !snapshot.isExpired(now, properties.getStatusCacheTtl())) {
            return snapshot;
        }
        InstanceStatus instance = collect(now);
        CachedStatus fresh = new CachedStatus(new CellStatus(now.toString(), List.of(instance)), now, instance.lagSeconds());
        cached = fresh;
        return fresh;
    }

    private InstanceStatus collect(Instant now) {
        InstanceMetrics metrics = new InstanceMetrics();
        readWatermark(metrics);
        readDatabase(metrics);
        readSearchEngine(metrics);
        readState(metrics);
        readAclTracker(metrics, now);
        readEmbeddingBacklog(metrics);
        readClosureBacklog(metrics);
        recordLag(metrics, now);
        return StatusAssembler.assemble(properties.getInstanceId(), metrics, now);
    }

    private void readWatermark(InstanceMetrics metrics) {
        attempt(SOURCE_WATERMARK, () -> sources.watermarkReader().read().orElse(null), metrics)
                .ifPresent(metrics::setWatermark);
    }

    private void readDatabase(InstanceMetrics metrics) {
        attempt(SOURCE_DATABASE, () -> boxed(sources.database().maxCommitTime()), metrics)
                .ifPresent(metrics::setDbMaxCommitTimeMs);
        IndexerWatermark watermark = metrics.getWatermark();
        if (watermark != null && watermark.getLastSuccessfulToTimeEpochMs() > 0) {
            long since = watermark.getLastSuccessfulToTimeEpochMs();
            attempt(SOURCE_DATABASE, () -> sources.database().countTransactionsAfter(since), metrics)
                    .ifPresent(metrics::setTransactionsRemaining);
        }
    }

    private void readSearchEngine(InstanceMetrics metrics) {
        SearchEngineProbe searchEngine = sources.searchEngine();
        attempt(SOURCE_NODE_INDEX, () -> searchEngine.countDocuments(indexNames.contentIndex()), metrics)
                .ifPresent(metrics::setNodesInIndex);
        attempt(SOURCE_DEAD_LETTER, () -> searchEngine.countDocuments(indexNames.deadLetterIndex()), metrics)
                .ifPresent(metrics::setDeadLetterSize);
        attempt(SOURCE_STORE_SIZE, () -> boxed(searchEngine.storeSizeBytes(indexNames.contentIndex())), metrics)
                .ifPresent(metrics::setStoreSizeBytes);
        attempt(SOURCE_CLUSTER, searchEngine::clusterHealth, metrics).ifPresent(metrics::setClusterHealth);
    }

    private void readState(InstanceMetrics metrics) {
        Optional<AdminJobState> job = sources.jobRunner().currentJob();
        job.ifPresent(metrics::setAdminJob);
        boolean jobRunning = job.map(AdminJobState::isRunning).orElse(false);
        attempt(SOURCE_SCHEDULER, () -> IndexerStateResolver.resolve(schedulerView(), jobRunning), metrics)
                .ifPresent(metrics::setState);
    }

    private void readAclTracker(InstanceMetrics metrics, Instant now) {
        Optional<AclTrackingStatus> status = attempt(SOURCE_ACL, () -> sources.aclTracker().status().orElse(null), metrics);
        if (status.isEmpty()) {
            return;
        }
        AclTrackingStatus acl = status.get();
        if (acl.lastSuccessfulToEpochMs() > 0) {
            metrics.setAclLagSeconds(Math.max(0L, now.toEpochMilli() - acl.lastSuccessfulToEpochMs()) / MILLIS_PER_SECOND);
        }
        String problem = aclProblemOf(acl);
        if (problem != null) {
            metrics.addError(SOURCE_ACL + SOURCE_SEPARATOR + problem);
            if (IndexerStateResolver.RUNNING.equals(metrics.getState())) {
                metrics.setState(IndexerStateResolver.FAILING);
            }
        }
    }

    private void readEmbeddingBacklog(InstanceMetrics metrics) {
        attempt(SOURCE_EMBEDDING, () -> boxed(sources.embedding().backlog()), metrics).ifPresent(metrics::setEmbeddingBacklog);
    }

    private void readClosureBacklog(InstanceMetrics metrics) {
        attempt(SOURCE_CLOSURES, () -> boxed(sources.closures().backlog()), metrics).ifPresent(metrics::setClosureBacklog);
    }

    /**
     * @param acl the ACL tracker snapshot
     * @return what is wrong with the tracker, or {@code null} when it is healthy
     */
    static String aclProblemOf(AclTrackingStatus acl) {
        if (!acl.running()) {
            return ACL_STOPPED;
        }
        if (acl.consecutiveFailures() > 0) {
            return acl.consecutiveFailures() + ACL_FAILING;
        }
        return null;
    }

    private IndexerStateResolver.SchedulerView schedulerView() {
        Optional<SmartLifecycle> scheduler = sources.upstream().continuousService();
        boolean running = scheduler.map(SmartLifecycle::isRunning).orElse(false);
        String monitorState = sources.upstream().monitor()
                .map(HealthIndicator::health)
                .map(health -> health.getDetails().get(MONITOR_STATE_DETAIL))
                .map(String::valueOf)
                .orElse(null);
        boolean windowInFlight = !running && scheduler.isPresent() && sources.upstream().isWindowRunning();
        return new IndexerStateResolver.SchedulerView(scheduler.isPresent(), running, monitorState, windowInFlight);
    }

    private void recordLag(InstanceMetrics metrics, Instant now) {
        IndexerWatermark watermark = metrics.getWatermark();
        Long watermarkMs = watermark == null ? null : watermark.getLastSuccessfulToTimeEpochMs();
        Long lag = StatusAssembler.lagSeconds(watermarkMs, metrics.getDbMaxCommitTimeMs());
        if (lag == null) {
            return;
        }
        lagHistory.record(now.toEpochMilli(), lag);
        metrics.setEstimatedCatchUpSeconds(boxed(lagHistory.estimateRemainingSeconds()));
    }

    private static <T> Optional<T> attempt(String source, ProbeCall<T> call, InstanceMetrics metrics) {
        try {
            return Optional.ofNullable(call.call());
        } catch (Exception e) {
            LOGGER.warn("Status probe '{}' failed: {}", source, e.getMessage());
            LOGGER.debug("Status probe '{}' failure", source, e);
            metrics.addError(genericErrorOf(source, e));
            return Optional.empty();
        }
    }

    /**
     * @param source the probe
     * @param e its failure
     * @return the message exposed to read-only callers: the source and the exception class only
     */
    static String genericErrorOf(String source, Exception e) {
        return source + SOURCE_SEPARATOR + UNAVAILABLE + e.getClass().getSimpleName() + UNAVAILABLE_END;
    }

    private static Long boxed(OptionalLong value) {
        return value.isPresent() ? value.getAsLong() : null;
    }

    /**
     * A probe call that may throw any exception.
     *
     * @param <T> the result type
     */
    @FunctionalInterface
    interface ProbeCall<T> {

        /**
         * Runs the probe.
         *
         * @return the value, or {@code null} when there is none
         * @throws Exception on any failure
         */
        @SuppressWarnings("java:S112")
        T call() throws Exception;
    }

    private record CachedStatus(CellStatus status, Instant collectedAt, Long lagSeconds) {

        boolean isExpired(Instant now, Duration ttl) {
            return !now.isBefore(collectedAt.plus(ttl));
        }
    }
}
