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
package fr.becpg.search.indexer.closure;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * Recomputes in the background the closures of the entities the cascade queued in the {@link ClosureBacklog}, so they
 * are updated even when nothing else changes.
 * <p>
 * Every interval, on its own thread and never concurrently with itself, it reads the oldest entries of the index of
 * this instance (at most the batch size), groups them by index and scope, keeps the nodes still present in the database,
 * recomputes their closures from the database and writes them as partial updates, then removes the entries. A node that
 * no longer exists is removed from the backlog. A transient failure (search engine or database) keeps the entries for
 * the next run. It may run while the indexing step writes the same documents: both write closures read from the
 * database, so the last write is right. No error ever escapes the scheduled task: the executor would otherwise cancel
 * every later run silently.
 */
public class ClosureBacklogDrainer implements SmartLifecycle {

    private static final Logger LOGGER = LoggerFactory.getLogger(ClosureBacklogDrainer.class);
    private static final String THREAD_NAME = "becpg-closure-backlog";
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 60;

    private final DrainParts parts;
    private final Supplier<String> indexName;
    private final DrainSettings settings;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, THREAD_NAME);
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean();
    private ScheduledFuture<?> scheduledFuture;

    /**
     * The collaborators of the drainer.
     *
     * @param backlog the durable queue
     * @param reader the closure reader
     * @param writer the bulk writer of partial updates
     * @param qnameIds resolves the qname ids of the closure queries, once per run
     * @param mappingReady whether the beCPG fields are mapped in an index, so they can be written
     */
    public record DrainParts(ClosureBacklog backlog, ClosureReader reader, EntityDocumentWriter writer,
            Supplier<ClosureQNameIds> qnameIds, Predicate<String> mappingReady) {
    }

    /**
     * @param batchSize the maximum number of entries recomputed by one run
     * @param interval the delay between two runs
     */
    public record DrainSettings(int batchSize, Duration interval) {
    }

    record GroupKey(String index, ClosureScope scope) {
    }

    /**
     * @param parts the collaborators
     * @param indexName the index or alias name of this instance
     * @param settings the batch size and interval
     */
    public ClosureBacklogDrainer(DrainParts parts, Supplier<String> indexName, DrainSettings settings) {
        this.parts = parts;
        this.indexName = indexName;
        this.settings = settings;
    }

    @Override
    public synchronized void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        long intervalMs = settings.interval().toMillis();
        LOGGER.info("Starting the closure backlog drainer (interval={}, batchSize={})", settings.interval(),
                settings.batchSize());
        scheduledFuture = scheduler.scheduleWithFixedDelay(this::runSafely, intervalMs, intervalMs, TimeUnit.MILLISECONDS);
    }

    @Override
    public synchronized void stop() {
        if (running.compareAndSet(true, false) && scheduledFuture != null) {
            scheduledFuture.cancel(false);
            LOGGER.info("Closure backlog drainer stopped");
        }
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    /**
     * Stops the drainer thread, waiting for a running batch to finish.
     */
    public void destroy() {
        stop();
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * @return the number of entities queued for the index of this instance
     * @throws IOException if the store cannot be reached
     */
    public OptionalLong backlog() throws IOException {
        return OptionalLong.of(parts.backlog().size(indexName.get()));
    }

    /**
     * Recomputes one batch of entries.
     *
     * @return the number of entries removed from the backlog
     */
    int drain() {
        String index = indexName.get();
        List<ClosureBacklog.Entry> entries = readEntries(index);
        if (entries.isEmpty() || !parts.mappingReady().test(index)) {
            return 0;
        }
        ClosureQNameIds ids = parts.qnameIds().get();
        List<ClosureBacklog.Entry> done = new ArrayList<>();
        for (List<ClosureBacklog.Entry> group : groupByIndexAndScope(entries).values()) {
            if (!recompute(group, ids)) {
                break;
            }
            done.addAll(group);
        }
        removeEntries(done);
        return done.size();
    }

    /**
     * @param entries some entries, oldest first
     * @return the entries by index and scope, in order of their oldest entry
     */
    static Map<GroupKey, List<ClosureBacklog.Entry>> groupByIndexAndScope(List<ClosureBacklog.Entry> entries) {
        Map<GroupKey, List<ClosureBacklog.Entry>> groups = new LinkedHashMap<>();
        for (ClosureBacklog.Entry entry : entries) {
            groups.computeIfAbsent(new GroupKey(entry.index(), entry.scope()), key -> new ArrayList<>()).add(entry);
        }
        return groups;
    }

    private void runSafely() {
        try {
            int drained = drain();
            if (drained > 0 && LOGGER.isDebugEnabled()) {
                LOGGER.debug("Closure backlog: {} entities recomputed", drained);
            }
        } catch (RuntimeException | Error e) {
            LOGGER.warn("Closure backlog run failed, entries kept for the next run: {}", e.toString(), e);
        }
    }

    private List<ClosureBacklog.Entry> readEntries(String index) {
        try {
            return parts.backlog().next(index, settings.batchSize());
        } catch (IOException e) {
            LOGGER.warn("Cannot read the closure backlog of {}, next attempt in {}: {}", index, settings.interval(),
                    e.getMessage());
            return List.of();
        }
    }

    /**
     * @return whether the closures of the group were written, so its entries can be removed
     */
    private boolean recompute(List<ClosureBacklog.Entry> group, ClosureQNameIds ids) {
        ClosureBacklog.Entry first = group.get(0);
        try {
            List<EntityNode> live = liveNodes(group);
            write(first.index(), first.scope(), live, ids);
            if (LOGGER.isDebugEnabled()) {
                LOGGER.debug("Closure backlog: {} closures ({}) recomputed in {}, {} nodes gone", live.size(), first.scope(),
                        first.index(), group.size() - live.size());
            }
            return true;
        } catch (RuntimeException e) {
            LOGGER.warn("Cannot recompute {} closures ({}) of the backlog of {}, kept for the next run: {}", group.size(),
                    first.scope(), first.index(), e.getMessage());
            return false;
        }
    }

    private List<EntityNode> liveNodes(List<ClosureBacklog.Entry> group) {
        List<String> uuids = new ArrayList<>(group.size());
        for (ClosureBacklog.Entry entry : group) {
            uuids.add(entry.node().uuid());
        }
        return parts.reader().nodesByUuid(uuids);
    }

    private void write(String index, ClosureScope scope, List<EntityNode> nodes, ClosureQNameIds ids) {
        if (nodes.isEmpty()) {
            return;
        }
        Map<Long, Map<String, List<String>>> values = parts.reader().read(EntityDocumentWriter.idsOf(nodes), scope, ids);
        parts.writer().write(index, EntityDocumentWriter.documentsOf(nodes, values));
    }

    private void removeEntries(List<ClosureBacklog.Entry> done) {
        try {
            parts.backlog().remove(done);
        } catch (IOException e) {
            LOGGER.warn("Cannot remove {} recomputed entries from the closure backlog, they will be recomputed again: {}",
                    done.size(), e.getMessage());
        }
    }

    @Override
    public synchronized void stop(Runnable callback) {
        stop();
        callback.run();
    }
}
