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

import java.io.IOException;
import java.time.Clock;
import java.util.OptionalLong;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.context.request.async.DeferredResult;

/**
 * Long-poll behind {@code GET /becpg/api/v1/await}: answers once the upstream watermark has passed a repository commit time.
 * <p>
 * Requests are parked as {@link DeferredResult}s, so no servlet thread is held while waiting. A single scheduler thread reads the watermark once per poll interval for all pending requests (and not at all when none is pending), refreshes the node index once for every request satisfied by the same read, and answers the expired ones with 408. A request never triggers a read or a refresh of its own: whatever the request rate, the cluster sees at most one watermark read and one refresh per poll interval. The number of pending requests is capped; above the cap the endpoint answers 429. A commit time that is not positive or lies more than a day ahead is refused with 400.
 * <p>
 * The wait does not depend on the polling delay of the continuous indexing: as soon as a cycle started now would cover a pending request (its commit time plus the margin has passed), the poll asks the {@link CycleTrigger} and the ACL tracker for a cycle, at most once per such moment, and the request is answered at the first poll after that cycle advanced the watermark.
 */
public class AwaitService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AwaitService.class);
    private static final String THREAD_NAME = "becpg-await";
    private static final long DEFERRED_SAFETY_MS = 5_000L;
    private static final long NO_WATERMARK = -1L;
    private static final String INDEXED = "Indexed";
    private static final String TIMED_OUT = "Timed out waiting for the indexer";
    private static final String TOO_MANY = "Too many pending await requests";
    private static final String INVALID_COMMIT_TIME = "Invalid commit time";
    private static final long MAX_COMMIT_TIME_AHEAD_MS = 86_400_000L;

    private final AdminProperties.Await settings;
    private final AwaitSources sources;
    private final Clock clock;
    private final AwaitRegistry<DeferredResult<ResponseEntity<AwaitResponse>>> registry;
    private final AtomicLong lastWatermark = new AtomicLong(NO_WATERMARK);
    private final AtomicLong lastCycleRequest = new AtomicLong(Long.MIN_VALUE);
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, THREAD_NAME);
        thread.setDaemon(true);
        return thread;
    });

    /**
     * Creates the service; {@link #start()} must be called before use.
     *
     * @param settings the await settings
     * @param sources the watermark reader, search engine and status
     * @param clock the clock
     */
    public AwaitService(AdminProperties.Await settings, AwaitSources sources, Clock clock) {
        this.settings = settings;
        this.sources = sources;
        this.clock = clock;
        this.registry = new AwaitRegistry<>(settings.getMaxConcurrent());
    }

    /**
     * Starts the polling thread.
     */
    public void start() {
        long interval = settings.getPollInterval().toMillis();
        scheduler.scheduleWithFixedDelay(this::tick, interval, interval, TimeUnit.MILLISECONDS);
    }

    /**
     * Stops the polling thread; pending requests then end on their own timeout.
     */
    public void shutdown() {
        scheduler.shutdownNow();
    }

    /**
     * Parks a request until the watermark passes the commit time or the timeout elapses.
     *
     * @param commitTime the repository commit time in epoch milliseconds
     * @param timeoutMs the requested timeout, or {@code null} for the default; capped to the configured maximum
     * @return the deferred answer
     */
    public DeferredResult<ResponseEntity<AwaitResponse>> await(long commitTime, Long timeoutMs) {
        long timeout = effectiveTimeout(timeoutMs);
        long now = clock.millis();
        DeferredResult<ResponseEntity<AwaitResponse>> result = new DeferredResult<>(timeout + DEFERRED_SAFETY_MS);
        if (!isValidCommitTime(commitTime, now)) {
            result.setResult(ResponseEntity.badRequest()
                    .body(new AwaitResponse(false, commitTime, watermarkOrNull(), null, 0L, null, INVALID_COMMIT_TIME)));
            return result;
        }
        AwaitRegistry.Waiter<DeferredResult<ResponseEntity<AwaitResponse>>> waiter =
                new AwaitRegistry.Waiter<>(commitTime, now, now + timeout, result);
        if (!registry.tryRegister(waiter)) {
            result.setResult(ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(new AwaitResponse(false, commitTime, watermarkOrNull(), null, 0L, null, TOO_MANY)));
            return result;
        }
        result.onTimeout(() -> answerTimeout(waiter, clock.millis()));
        result.onCompletion(() -> registry.remove(waiter));
        return result;
    }

    /**
     * @param commitTime the requested commit time
     * @param nowMs the current time
     * @return whether the commit time can be waited for
     */
    static boolean isValidCommitTime(long commitTime, long nowMs) {
        return commitTime > 0 && commitTime <= nowMs + MAX_COMMIT_TIME_AHEAD_MS;
    }

    /**
     * Number of pending requests.
     *
     * @return the count
     */
    public int pendingCount() {
        return registry.size();
    }

    /**
     * Reads the watermark once and answers every request it satisfies or that expired.
     */
    void tick() {
        try {
            if (registry.size() == 0) {
                return;
            }
            long now = clock.millis();
            AwaitRegistry.Resolution<DeferredResult<ResponseEntity<AwaitResponse>>> resolution =
                    registry.resolve(new AwaitRegistry.Progress(readWatermark(), sources.aclTracker()::isCaughtUpTo), now,
                            settings.getMargin().toMillis());
            answerIndexed(resolution, now);
            resolution.expired().forEach(waiter -> answerTimeout(waiter, now));
            requestCycleIfNeeded(now);
        } catch (RuntimeException e) {
            LOGGER.warn("Await poll failed: {}", e.getMessage(), e);
        }
    }

    private void requestCycleIfNeeded(long now) {
        if (!registry.needsCycle(lastCycleRequest.get(), now, settings.getMargin().toMillis())) {
            return;
        }
        lastCycleRequest.set(now);
        CycleTrigger.PokeOutcome outcome = sources.cycleTrigger().poke();
        sources.aclTracker().requestCycle();
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Cycle requested for {} pending await requests: {}", registry.size(), outcome);
        }
    }

    long effectiveTimeout(Long requestedMs) {
        long maxTimeout = settings.getMaxTimeout().toMillis();
        if (requestedMs == null || requestedMs <= 0) {
            return Math.min(settings.getDefaultTimeout().toMillis(), maxTimeout);
        }
        return Math.min(requestedMs, maxTimeout);
    }

    private void answerIndexed(AwaitRegistry.Resolution<DeferredResult<ResponseEntity<AwaitResponse>>> resolution,
            long now) {
        if (resolution.satisfied().isEmpty()) {
            return;
        }
        boolean refreshed = refreshContentIndex();
        for (AwaitRegistry.Waiter<DeferredResult<ResponseEntity<AwaitResponse>>> waiter : resolution.satisfied()) {
            waiter.handle().setResult(ResponseEntity.ok(new AwaitResponse(true, waiter.commitTime(),
                    watermarkOrNull(), refreshed, now - waiter.registeredAtMs(), null, INDEXED)));
        }
    }

    private void answerTimeout(AwaitRegistry.Waiter<DeferredResult<ResponseEntity<AwaitResponse>>> waiter, long now) {
        registry.remove(waiter);
        OptionalLong lag = sources.statusService().lastKnownLagSeconds();
        AwaitResponse body = new AwaitResponse(false, waiter.commitTime(), watermarkOrNull(), null,
                now - waiter.registeredAtMs(), lag.isPresent() ? lag.getAsLong() : null, TIMED_OUT);
        waiter.handle().setResult(ResponseEntity.status(HttpStatus.REQUEST_TIMEOUT).body(body));
    }

    private OptionalLong readWatermark() {
        try {
            OptionalLong watermark = sources.watermarkReader().read()
                    .map(IndexerWatermark::getLastSuccessfulToTimeEpochMs)
                    .filter(value -> value > 0)
                    .map(OptionalLong::of)
                    .orElse(OptionalLong.empty());
            watermark.ifPresent(lastWatermark::set);
            return watermark;
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("Cannot read the watermark: {}", e.getMessage());
            return OptionalLong.empty();
        }
    }

    private boolean refreshContentIndex() {
        try {
            sources.searchEngine().refresh(sources.contentIndex());
            return true;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Cannot refresh index {}: {}", sources.contentIndex(), e.getMessage());
            return false;
        }
    }

    private Long watermarkOrNull() {
        long watermark = lastWatermark.get();
        return watermark == NO_WATERMARK ? null : watermark;
    }
}
