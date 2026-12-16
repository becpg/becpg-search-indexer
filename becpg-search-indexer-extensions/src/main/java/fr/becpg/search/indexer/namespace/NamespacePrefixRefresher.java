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
package fr.becpg.search.indexer.namespace;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.SmartInitializingSingleton;

/**
 * Replaces the static namespace prefix map of the upstream indexer with the namespaces of the content models of the repository, so that a client model deployed on one instance is indexed without editing a file.
 * <p>
 * The first read runs once every singleton exists and before the continuous indexing starts. A namespace met in a node
 * and not known yet (a client model deployed since the last read) makes the models be read again at once
 * ({@link #resolveUnknown(String)}), so its properties are not dropped while waiting for the next refresh. When the repository does not answer (not started yet, wrong secret), the indexer keeps the prefix file with a WARN and tries again every {@code retryInterval}; once read, the models are refreshed every {@code refreshInterval} (only the changed models are read again). The repository namespaces are merged onto the prefix file, so a namespace only the file knows is never lost.
 */
public class NamespacePrefixRefresher implements SmartInitializingSingleton, DisposableBean {

    private static final Logger LOGGER = LoggerFactory.getLogger(NamespacePrefixRefresher.class);
    private static final String THREAD_NAME = "becpg-namespace-refresh";

    /** How long a namespace still unknown after a read of the models is not asked for again. */
    static final Duration UNKNOWN_NAMESPACE_RETRY = Duration.ofSeconds(60);

    private final RepositoryNamespaceCatalog catalog;
    private final Map<String, String> filePrefixes;
    private final Consumer<Map<String, String>> target;
    private final RefreshSchedule schedule;
    private final String repositoryUrl;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, THREAD_NAME);
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, Long> unknownUntil = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    private boolean loaded;
    private String lastFailure;

    /**
     * @param catalog the repository models
     * @param filePrefixes the prefixes of the static file, URI to prefix
     * @param target receives the merged map ({@code PrefixNamespaceConfig#setPrefixUriMap})
     * @param schedule the refresh and retry delays
     */
    public NamespacePrefixRefresher(RepositoryNamespaceCatalog catalog, Map<String, String> filePrefixes,
            Consumer<Map<String, String>> target, RefreshSchedule schedule) {
        this(catalog, filePrefixes, target, schedule, System::currentTimeMillis);
    }

    NamespacePrefixRefresher(RepositoryNamespaceCatalog catalog, Map<String, String> filePrefixes, Consumer<Map<String, String>> target,
            RefreshSchedule schedule, LongSupplier clock) {
        this.clock = clock;
        this.catalog = catalog;
        this.filePrefixes = Map.copyOf(filePrefixes);
        this.target = target;
        this.schedule = schedule;
        this.repositoryUrl = schedule.repositoryUrl();
    }

    @Override
    public void afterSingletonsInstantiated() {
        scheduleNext(refreshNow());
    }

    @Override
    public void destroy() {
        scheduler.shutdownNow();
    }

    /**
     * Reads the changed repository models and publishes the merged map when it changed.
     *
     * @return whether the repository answered
     */
    synchronized boolean refreshNow() {
        try {
            boolean changed = catalog.refresh();
            if (changed || !loaded) {
                publish();
            }
            loaded = true;
            lastFailure = null;
            return true;
        } catch (IOException | RuntimeException e) {
            reportFailure(e);
            return false;
        }
    }

    /**
     * Gives the prefix of a namespace the published map does not know, after reading the repository models again. A
     * namespace still unknown is not asked for again before {@link #UNKNOWN_NAMESPACE_RETRY}, so that a namespace no model
     * declares does not make every node read the models.
     *
     * @param uri the namespace URI
     * @return its prefix, or {@code null} when no model declares it
     */
    String resolveUnknown(String uri) {
        long now = clock.getAsLong();
        Long retryAt = unknownUntil.get(uri);
        if ((retryAt != null) && (now < retryAt)) {
            return null;
        }
        String prefix = refreshNow() ? catalog.prefixesByUri().get(uri) : null;
        if (prefix == null) {
            unknownUntil.put(uri, now + UNKNOWN_NAMESPACE_RETRY.toMillis());
        } else {
            unknownUntil.remove(uri);
            LOGGER.info("Namespace {} read from the repository models on first use, prefix {}", uri, prefix);
        }
        return prefix;
    }

    /**
     * @param filePrefixes the prefixes of the static file
     * @param repositoryPrefixes the prefixes of the repository models
     * @return the file prefixes overlaid by the repository ones, immutable
     */
    static Map<String, String> merge(Map<String, String> filePrefixes, Map<String, String> repositoryPrefixes) {
        Map<String, String> merged = new HashMap<>(filePrefixes);
        merged.putAll(repositoryPrefixes);
        return Map.copyOf(merged);
    }

    private void publish() {
        Map<String, String> repositoryPrefixes = catalog.prefixesByUri();
        target.accept(merge(filePrefixes, repositoryPrefixes));
        LOGGER.info("Namespace prefixes: {} read from {} content models of {}, {} from the prefix file", repositoryPrefixes.size(),
                catalog.modelCount(), repositoryUrl, filePrefixes.size());
    }

    private void reportFailure(Exception e) {
        String failure = e.getClass().getSimpleName() + ": " + e.getMessage();
        if (failure.equals(lastFailure)) {
            return;
        }
        lastFailure = failure;
        if (loaded) {
            LOGGER.warn("Cannot refresh the namespace prefixes from {}, keeping the last ones: {}", repositoryUrl, failure);
        } else {
            LOGGER.warn("Cannot read the namespace prefixes from {}: indexing with the prefix file only until it answers"
                    + " (retry every {}): {}", repositoryUrl, schedule.retryInterval(), failure);
        }
    }

    private void scheduleNext(boolean succeeded) {
        Duration delay = succeeded ? schedule.refreshInterval() : schedule.retryInterval();
        if (scheduler.isShutdown()) {
            return;
        }
        scheduler.schedule(() -> scheduleNext(refreshNow()), delay.toMillis(), TimeUnit.MILLISECONDS);
    }

    /**
     * Delays of the refresher.
     *
     * @param repositoryUrl the repository base URL, for the logs
     * @param refreshInterval the delay between two refreshes once the models were read
     * @param retryInterval the delay between two attempts while the repository does not answer
     */
    public record RefreshSchedule(String repositoryUrl, Duration refreshInterval, Duration retryInterval) {
    }
}
