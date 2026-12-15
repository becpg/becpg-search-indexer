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

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the instance registry file at start-up and then at a fixed delay, and hands every valid content to a listener (the {@link InstanceLifecycleManager}), which applies the difference.
 * <p>
 * The file is polled rather than watched: Kubernetes updates a mounted Secret by swapping a symbolic link, which {@code WatchService} does not report reliably. Parsing a small YAML file every 30 s costs nothing and also catches a changed secret file. When the file cannot be read or parsed, the last valid registry is handed again, so the running set is kept and the failed starts are still retried; the error is logged once until it changes and exposed by {@link #status()}.
 */
public class InstanceRegistryLoader {

    private static final Logger LOGGER = LoggerFactory.getLogger(InstanceRegistryLoader.class);
    private static final String THREAD_NAME = "becpg-instance-registry";

    private final RegistrySource source;
    private final InstanceRegistryParser parser;
    private final Consumer<InstanceRegistry> listener;
    private final Clock clock;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, THREAD_NAME);
        thread.setDaemon(true);
        return thread;
    });
    private InstanceRegistry lastValid = InstanceRegistry.EMPTY;
    private volatile RegistryStatus status = new RegistryStatus(null, null, List.of());

    /**
     * @param source reads the registry file
     * @param parser validates it
     * @param listener receives every valid registry
     * @param clock the clock
     */
    public InstanceRegistryLoader(RegistrySource source, InstanceRegistryParser parser, Consumer<InstanceRegistry> listener,
            Clock clock) {
        this.source = source;
        this.parser = parser;
        this.listener = listener;
        this.clock = clock;
    }

    /**
     * Reads the registry now, then every {@code interval}.
     *
     * @param interval the delay between two reads
     */
    public void start(Duration interval) {
        scheduler.scheduleWithFixedDelay(this::pollSafely, 0L, interval.toMillis(), TimeUnit.MILLISECONDS);
    }

    /**
     * Stops polling.
     */
    public void shutdown() {
        scheduler.shutdownNow();
    }

    /**
     * Reads, validates and applies the registry once.
     */
    synchronized void poll() {
        InstanceRegistry registry;
        try {
            registry = parser.parse(source.read());
        } catch (IOException | InvalidRegistryException e) {
            recordFailure(e);
            listener.accept(lastValid);
            return;
        }
        recordSuccess(registry);
        lastValid = registry;
        listener.accept(registry);
    }

    /**
     * @return when the registry was last read successfully, the current file-level error and the rejected entries
     */
    public RegistryStatus status() {
        return status;
    }

    private void pollSafely() {
        try {
            poll();
        } catch (RuntimeException e) {
            LOGGER.error("Instance registry poll failed", e);
        }
    }

    private void recordFailure(Exception e) {
        String error = e.getClass().getSimpleName() + ": " + e.getMessage();
        if (!Objects.equals(error, status.lastError())) {
            LOGGER.error("Instance registry {} not applied, the running instances are kept: {}", source.describe(), error);
        }
        status = new RegistryStatus(status.loadedAt(), error, status.rejections());
    }

    private void recordSuccess(InstanceRegistry registry) {
        if (!registry.rejections().equals(status.rejections())) {
            for (String rejection : registry.rejections()) {
                LOGGER.error("Instance registry entry skipped: {}", rejection);
            }
        }
        if (status.lastError() != null) {
            LOGGER.info("Instance registry {} readable again", source.describe());
        }
        status = new RegistryStatus(Instant.now(clock).toString(), null, registry.rejections());
    }

    /**
     * Health of the registry file.
     *
     * @param loadedAt when the file was last read and validated (ISO-8601), {@code null} before the first success
     * @param lastError why the current file is not applied, {@code null} when it is
     * @param rejections the entries of the applied file that were skipped
     */
    public record RegistryStatus(String loadedAt, String lastError, List<String> rejections) {
    }

    /**
     * Where the registry comes from.
     */
    public interface RegistrySource {

        /**
         * @return the registry text
         * @throws IOException when it cannot be read
         */
        String read() throws IOException;

        /**
         * @return the location, for the logs
         */
        String describe();
    }
}
