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
package fr.becpg.search.indexer.multiinstance;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;

/**
 * Keeps one child context per registry entry: applies each registry handed by the {@link InstanceRegistryLoader} as a diff (start the added entries, stop then start the changed ones, stop the removed ones) without touching the others.
 * <p>
 * Starts and stops run on a bounded executor ({@code becpg.indexer.multi-instance.start-parallelism} threads), so a slow child never blocks the registry thread nor the others. The operations of one id are chained, so a stop always runs after the start it follows. A child that fails to start is marked {@link InstanceState#FAILED_TO_START} and started again after the {@link StartRetryPolicy} delay, at the next registry poll. The watermark lives in OpenSearch, so a restarted child resumes where it stopped. Thread-safe.
 */
public class InstanceLifecycleManager implements Consumer<InstanceRegistry> {

    private static final Logger LOGGER = LoggerFactory.getLogger(InstanceLifecycleManager.class);

    private final InstanceContextFactory factory;
    private final ExecutorService executor;
    private final LifecycleSettings settings;
    private final Clock clock;
    private final Map<String, InstanceSlot> slots = new LinkedHashMap<>();
    private final Map<String, CompletableFuture<Void>> pendingOperations = new HashMap<>();

    /**
     * @param factory starts the children
     * @param executor runs the starts and stops; shut down by {@link #shutdown()}
     * @param settings the start retry delays and the stop timeout
     * @param clock the clock
     */
    public InstanceLifecycleManager(InstanceContextFactory factory, ExecutorService executor, LifecycleSettings settings,
            Clock clock) {
        this.factory = factory;
        this.executor = executor;
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * Timing of the life cycle operations.
     *
     * @param retryPolicy the delay before starting a failed child again
     * @param stopTimeout how long {@link #shutdown()} waits for the children to close
     */
    public record LifecycleSettings(StartRetryPolicy retryPolicy, Duration stopTimeout) {
    }

    /**
     * Applies a registry, then starts again the failed children whose delay elapsed.
     *
     * @param registry the valid registry
     */
    @Override
    public synchronized void accept(InstanceRegistry registry) {
        InstanceRegistryDiff diff = InstanceRegistryDiff.between(runningFingerprints(), registry.instances());
        if (!diff.isEmpty()) {
            LOGGER.info("Instance registry changed: start {}, restart {}, stop {}", idsOf(diff.added()),
                    idsOf(diff.changed()), diff.removed());
        }
        diff.removed().forEach(this::remove);
        diff.changed().forEach(this::replace);
        diff.added().forEach(this::add);
        retryDueStarts();
    }

    /**
     * @return a view of every instance, in registry order
     */
    public synchronized List<InstanceView> instances() {
        List<InstanceView> views = new ArrayList<>(slots.size());
        for (InstanceSlot slot : slots.values()) {
            views.add(slot.view());
        }
        return views;
    }

    /**
     * @param id an instance id
     * @return the view of that instance, or empty when it is not in the registry
     */
    public synchronized Optional<InstanceView> instance(String id) {
        return Optional.ofNullable(slots.get(id)).map(InstanceSlot::view);
    }

    /**
     * @param id an instance id
     * @return its child, or empty when it is not running
     */
    public synchronized Optional<RunningInstance> running(String id) {
        return Optional.ofNullable(slots.get(id)).flatMap(InstanceSlot::running);
    }

    /**
     * Stops every child, waiting at most the stop timeout in total, then the executor.
     */
    public void shutdown() {
        Duration timeout = settings.stopTimeout();
        CompletableFuture<?>[] stops;
        synchronized (this) {
            new ArrayList<>(slots.keySet()).forEach(this::remove);
            stops = pendingOperations.values().toArray(new CompletableFuture<?>[0]);
        }
        try {
            CompletableFuture.allOf(stops).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            LOGGER.warn("Instances not all stopped within {}: {}", timeout, e.getClass().getSimpleName());
        }
        executor.shutdownNow();
    }

    private Map<String, String> runningFingerprints() {
        Map<String, String> fingerprints = new HashMap<>();
        for (InstanceSlot slot : slots.values()) {
            fingerprints.put(slot.definition().id(), slot.definition().fingerprint());
        }
        return fingerprints;
    }

    private void remove(String id) {
        InstanceSlot slot = slots.remove(id);
        submit(id, () -> stop(slot));
    }

    private void replace(InstanceDefinition definition) {
        InstanceSlot previous = slots.get(definition.id());
        InstanceSlot fresh = new InstanceSlot(definition);
        slots.put(definition.id(), fresh);
        submit(definition.id(), () -> {
            stop(previous);
            start(fresh);
        });
    }

    private void add(InstanceDefinition definition) {
        InstanceSlot slot = new InstanceSlot(definition);
        slots.put(definition.id(), slot);
        submit(definition.id(), () -> start(slot));
    }

    private void retryDueStarts() {
        Instant now = clock.instant();
        for (InstanceSlot slot : slots.values()) {
            if (slot.isRetryDue(now)) {
                slot.markStarting();
                submit(slot.definition().id(), () -> start(slot));
            }
        }
    }

    private void submit(String id, Runnable operation) {
        CompletableFuture<Void> previous = pendingOperations.getOrDefault(id, CompletableFuture.completedFuture(null));
        pendingOperations.put(id, previous.thenRunAsync(operation, executor).exceptionally(failure -> {
            LOGGER.error("Life cycle operation of instance {} failed", id, failure);
            return null;
        }));
    }

    private void start(InstanceSlot slot) {
        String id = slot.definition().id();
        if (!isCurrent(slot)) {
            return;
        }
        LOGGER.info("Starting instance {}", slot.definition());
        try {
            RunningInstance instance = factory.start(slot.definition());
            if (adopt(slot, instance)) {
                LOGGER.info("Instance {} started", id);
            } else {
                instance.close();
            }
        } catch (RuntimeException e) {
            Duration delay = settings.retryPolicy().delayAfter(slot.failedAttempts() + 1);
            Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
            slot.markFailed(cause.getClass().getSimpleName(), clock.instant().plus(delay));
            LOGGER.error("Instance {} failed to start, next attempt in {}", id, delay, e);
        }
    }

    private static void stop(InstanceSlot slot) {
        if (slot == null) {
            return;
        }
        Optional<RunningInstance> instance = slot.markStopping();
        if (instance.isEmpty()) {
            return;
        }
        LOGGER.info("Stopping instance {}", slot.definition().id());
        try {
            instance.get().close();
        } catch (RuntimeException e) {
            LOGGER.error("Instance {} did not stop cleanly", slot.definition().id(), e);
        }
    }

    private synchronized boolean isCurrent(InstanceSlot slot) {
        return slots.get(slot.definition().id()) == slot;
    }

    private synchronized boolean adopt(InstanceSlot slot, RunningInstance instance) {
        if (!isCurrent(slot)) {
            return false;
        }
        slot.markRunning(instance);
        return true;
    }

    private static List<String> idsOf(List<InstanceDefinition> definitions) {
        return definitions.stream().map(InstanceDefinition::id).toList();
    }
}
