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
package fr.becpg.search.indexer.startup;

import java.time.Clock;
import java.time.Duration;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * Holds the start of the indexing schedulers until the repository has created the content index with its mapping.
 * <p>
 * On a new stack the indexer can start before the repository: a document written into an index that has no mapping yet
 * makes OpenSearch derive one (every string becomes {@code text} plus {@code keyword}), the repository then fails to
 * install its own ({@code Mapper for [PATH] conflicts with existing mapper}) and exact, path and type queries return
 * wrong results for the life of the index. Starting in an earlier phase than the continuous indexing and the ACL
 * tracker, this gate blocks the start-up until the mapping is there, and fails it after the timeout so that the
 * container is restarted.
 */
public class ContentIndexReadinessGate implements SmartLifecycle {

    /** Starts before the upstream continuous indexing and the ACL tracker, both in the default phase. */
    static final int PHASE = SmartLifecycle.DEFAULT_PHASE - 1000;

    private static final Logger LOGGER = LoggerFactory.getLogger(ContentIndexReadinessGate.class);

    private final ContentIndexMappingProbe probe;
    private final Supplier<String> indexName;
    private final GateTiming timing;
    private volatile boolean running;

    /**
     * Polling settings of the gate.
     *
     * @param pollInterval delay between two reads of the mapping
     * @param timeout how long to wait before failing the start-up
     * @param clock time source
     * @param sleeper pause between two reads
     */
    public record GateTiming(Duration pollInterval, Duration timeout, Clock clock, Sleeper sleeper) {
    }

    /**
     * Pause between two reads, replaced in tests.
     */
    @FunctionalInterface
    public interface Sleeper {

        /**
         * @param duration how long to pause
         * @throws InterruptedException when the thread is interrupted
         */
        void sleep(Duration duration) throws InterruptedException;
    }

    /**
     * @param probe reads the content index mapping
     * @param indexName name of the content index
     * @param timing polling settings
     */
    public ContentIndexReadinessGate(ContentIndexMappingProbe probe, Supplier<String> indexName, GateTiming timing) {
        this.probe = probe;
        this.indexName = indexName;
        this.timing = timing;
    }

    @Override
    public void start() {
        String index = indexName.get();
        long deadline = timing.clock().millis() + timing.timeout().toMillis();
        boolean announced = false;
        while (!probe.isRepositoryMappingInstalled(index)) {
            if (timing.clock().millis() >= deadline) {
                throw new IllegalStateException("Index " + index + " still has no repository mapping after " + timing.timeout()
                        + ": start the repository with the search subsystem first");
            }
            if (!announced) {
                LOGGER.info("Waiting for the repository to create index {} with its mapping before indexing", index);
                announced = true;
            }
            pause();
        }
        LOGGER.info("Index {} has the repository mapping, indexing can start", index);
        running = true;
    }

    private void pause() {
        try {
            timing.sleeper().sleep(timing.pollInterval());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the content index mapping", e);
        }
    }

    @Override
    public void stop() {
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return PHASE;
    }
}
