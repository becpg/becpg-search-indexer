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
package fr.becpg.search.indexer.embedding;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * The embedding worker: one thread of its own takes the queued entity documents by batch and writes their vectors, so
 * the lexical indexing never waits for becpg-ai.
 * <p>
 * Before the first batch it checks that the cluster has the k-NN plugin and that the content index was created with
 * {@code index.knn: true}; when either is missing (the low-memory {@code opensearch-slim} image removes every plugin), it
 * logs one ERROR, empties and disables the queue and stops: the lexical indexing goes on unchanged. A batch that fails
 * transiently (search engine or becpg-ai unreachable, 5xx, 429) is retried with an exponential backoff; after the last
 * attempt, or when becpg-ai refuses it, its entities keep their previous vector until their next change.
 */
public class EmbeddingWorker implements SmartLifecycle {

    private static final Logger LOGGER = LoggerFactory.getLogger(EmbeddingWorker.class);
    private static final String THREAD_NAME = "becpg-embedding";

    private final EmbeddingQueue queue;
    private final EmbeddingProcessor processor;
    private final KnnSupportProbe probe;
    private final Supplier<String> indexName;
    private final WorkerSettings settings;
    private final AtomicLong written = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();
    private volatile int inFlight;
    private volatile ReadyState readyState = ReadyState.UNCHECKED;
    private volatile boolean running;
    private Thread thread;

    /**
     * @param queue the queue filled by the indexing step
     * @param processor computes and writes the vectors of a batch
     * @param probe checks the k-NN support of the cluster
     * @param indexName the name of the content index
     * @param settings the batch, polling and retry settings
     */
    public EmbeddingWorker(EmbeddingQueue queue, EmbeddingProcessor processor, KnnSupportProbe probe, Supplier<String> indexName,
            WorkerSettings settings) {
        this.queue = queue;
        this.processor = processor;
        this.probe = probe;
        this.indexName = indexName;
        this.settings = settings;
    }

    /**
     * Batch, polling and retry settings of the worker.
     *
     * @param batchSize the maximum number of documents of a batch
     * @param pollIntervalMs how long to wait for documents before checking whether to stop
     * @param backoff the attempts and pauses of a failing batch
     * @param sleeper pauses between two attempts, replaced in tests
     */
    public record WorkerSettings(int batchSize, long pollIntervalMs, RetryBackoff backoff, Sleeper sleeper) {
    }

    /**
     * Pause between two attempts.
     */
    @FunctionalInterface
    public interface Sleeper {

        /**
         * @param millis how long to pause
         * @throws InterruptedException when the thread is interrupted
         */
        void sleep(long millis) throws InterruptedException;
    }

    /** Whether the cluster was found able to hold the vectors. */
    enum ReadyState {
        UNCHECKED, READY, DISABLED
    }

    @Override
    public void start() {
        running = true;
        thread = new Thread(this::runLoop, THREAD_NAME);
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /**
     * @return the documents waiting for their vector, the batch in progress included; empty when the embedding is disabled
     */
    public OptionalLong backlog() {
        if (readyState == ReadyState.DISABLED) {
            return OptionalLong.empty();
        }
        return OptionalLong.of((long) queue.size() + inFlight);
    }

    /**
     * @return the vectors written since start-up
     */
    public long writtenCount() {
        return written.get();
    }

    /**
     * @return the documents left without a new vector after a refused or exhausted batch since start-up
     */
    public long failedCount() {
        return failed.get();
    }

    /**
     * Runs one iteration: checks the cluster once, then takes and processes one batch.
     *
     * @throws InterruptedException if the worker is stopped while waiting
     */
    void runOnce() throws InterruptedException {
        if (readyState == ReadyState.UNCHECKED) {
            checkKnnSupport();
            return;
        }
        if (readyState == ReadyState.DISABLED) {
            return;
        }
        List<String> documentIds = queue.poll(settings.batchSize(), settings.pollIntervalMs());
        if (!documentIds.isEmpty()) {
            processWithRetry(documentIds);
        }
    }

    /**
     * @return the current check state, for the tests
     */
    ReadyState readyState() {
        return readyState;
    }

    private void runLoop() {
        while (running && readyState != ReadyState.DISABLED) {
            try {
                runOnce();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                LOGGER.error("Embedding worker iteration failed, going on", e);
            }
        }
    }

    private void checkKnnSupport() throws InterruptedException {
        String index = indexName.get();
        try {
            if (!probe.isKnnPluginInstalled()) {
                disable("the OpenSearch k-NN plugin (" + OpenSearchKnnSupportProbe.KNN_PLUGIN + ") is not installed");
            } else if (!probe.isKnnIndex(index)) {
                disable("index " + index + " was not created with index.knn: true");
            } else {
                readyState = ReadyState.READY;
                LOGGER.info("Entity vectors enabled on index {}", index);
            }
        } catch (IOException | UncheckedIOException e) {
            LOGGER.warn("Cannot check the k-NN support of the cluster yet: {}", e.getMessage());
            settings.sleeper().sleep(settings.backoff().maxDelayMs());
        }
    }

    private void processWithRetry(List<String> documentIds) throws InterruptedException {
        inFlight = documentIds.size();
        try {
            int attempt = 1;
            while (!attemptBatch(documentIds, attempt)) {
                settings.sleeper().sleep(settings.backoff().delayMs(attempt));
                attempt++;
            }
        } finally {
            inFlight = 0;
        }
    }

    /**
     * @return {@code true} when the batch is done (written, refused or given up), {@code false} to try it again
     */
    private boolean attemptBatch(List<String> documentIds, int attempt) {
        try {
            written.addAndGet(processor.process(indexName.get(), documentIds));
            return true;
        } catch (IOException | UncheckedIOException e) {
            return giveUpAfter(documentIds, attempt, e);
        } catch (KnnUnavailableException e) {
            disable(e.getMessage());
            return true;
        } catch (RuntimeException e) {
            failed.addAndGet(documentIds.size());
            LOGGER.error("Batch of {} entities refused, their vectors are computed again with their next change", documentIds.size(), e);
            return true;
        }
    }

    private boolean giveUpAfter(List<String> documentIds, int attempt, Exception e) {
        if (settings.backoff().allowsRetryAfter(attempt)) {
            LOGGER.warn("Embedding attempt {} of {} entities failed, retrying: {}", attempt, documentIds.size(), e.getMessage());
            return false;
        }
        failed.addAndGet(documentIds.size());
        LOGGER.error("Gave up the vectors of {} entities after {} attempts: {}", documentIds.size(), attempt, e.getMessage());
        return true;
    }

    private void disable(String reason) {
        readyState = ReadyState.DISABLED;
        queue.disable();
        LOGGER.error("Entity vectors disabled although becpg.embedding.enabled=true: {}. The lexical indexing goes on; "
                + "use an OpenSearch image with the k-NN plugin and an index template setting index.knn (see becpg/docs/vectors.md)",
                reason);
    }
}
