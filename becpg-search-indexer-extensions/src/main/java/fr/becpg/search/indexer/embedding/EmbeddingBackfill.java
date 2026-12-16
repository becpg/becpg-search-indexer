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
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Offers every entity document of the index to the embedding queue, so that the entities indexed before the vectors were
 * enabled get one without a full reindex. The queue waits for room instead of dropping (the lexical indexing is not
 * involved), and the fingerprint of the text makes the entities whose vector is current cost one read and no becpg-ai
 * call. Runs on its own thread, one run at a time.
 */
public class EmbeddingBackfill {

    private static final Logger LOGGER = LoggerFactory.getLogger(EmbeddingBackfill.class);
    private static final String THREAD_NAME = "becpg-embedding-backfill";
    private static final int PAGE_SIZE = 1000;

    private final LabelSourceGateway gateway;
    private final EmbeddingQueue queue;
    private final Supplier<String> indexName;
    private final List<String> entityTypes;
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicLong offered = new AtomicLong();

    /**
     * @param gateway pages through the entity documents
     * @param queue the embedding queue
     * @param indexName the index or alias of the content documents
     * @param entityTypes the entity types that carry a vector
     */
    public EmbeddingBackfill(LabelSourceGateway gateway, EmbeddingQueue queue, Supplier<String> indexName, List<String> entityTypes) {
        this.gateway = gateway;
        this.queue = queue;
        this.indexName = indexName;
        this.entityTypes = List.copyOf(entityTypes);
    }

    /**
     * Starts a run unless one is in progress.
     *
     * @return whether a run was started
     */
    public boolean start() {
        if (queue.isDisabled() || !running.compareAndSet(false, true)) {
            return false;
        }
        Thread thread = new Thread(this::runGuarded, THREAD_NAME);
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    /**
     * @return whether a run is in progress
     */
    public boolean isRunning() {
        return running.get();
    }

    /**
     * @return the documents offered by the runs since start-up
     */
    public long offeredCount() {
        return offered.get();
    }

    /**
     * Pages through the entity documents and queues them, waiting for room.
     *
     * @throws IOException if the search engine cannot be reached
     * @throws InterruptedException if the run is interrupted
     */
    void run() throws IOException, InterruptedException {
        String index = indexName.get();
        LOGGER.info("Embedding backfill of {} started, types {}", index, entityTypes);
        gateway.scanIds(index, entityTypes, PAGE_SIZE, ids -> {
            int left = queue.offerWaiting(ids);
            offered.addAndGet((long) ids.size() - left);
        });
        LOGGER.info("Embedding backfill of {} queued {} documents", index, offered.get());
    }

    private void runGuarded() {
        try {
            run();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Embedding backfill failed, run it again once the search engine answers", e);
        } finally {
            running.set(false);
        }
    }
}
