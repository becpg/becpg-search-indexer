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
package fr.becpg.search.indexer.datalist;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import fr.becpg.search.indexer.namespace.ModelDiff;
import fr.becpg.search.indexer.namespace.RepositoryModelClient;

/**
 * Reads every content model of the repository ({@code /api/solr/modelsdiff} and {@code /api/solr/model}, the search
 * shared secret) and builds the nested data list types from them. The repository may start after the indexer: the read
 * is tried again until {@code wait} is spent.
 */
public class RepositoryDatalistModelLoader {

    private static final Logger LOGGER = LoggerFactory.getLogger(RepositoryDatalistModelLoader.class);

    private final RepositoryModelClient client;
    private final Duration wait;
    private final Duration retryInterval;
    private final Sleeper sleeper;

    /**
     * Pauses between two attempts.
     */
    @FunctionalInterface
    public interface Sleeper {

        /**
         * @param millis how long to pause
         * @throws InterruptedException when interrupted
         */
        void sleep(long millis) throws InterruptedException;
    }

    /**
     * @param client the repository model API
     * @param wait how long to keep trying while the repository does not answer
     * @param retryInterval the pause between two attempts
     * @param sleeper pauses
     */
    public RepositoryDatalistModelLoader(RepositoryModelClient client, Duration wait, Duration retryInterval, Sleeper sleeper) {
        this.client = client;
        this.wait = wait;
        this.retryInterval = retryInterval;
        this.sleeper = sleeper;
    }

    /**
     * @param selection the nested types
     * @return the model
     * @throws IOException when the repository did not answer in time or answered an unreadable model
     */
    public DatalistModel load(DatalistModelBuilder.Selection selection) throws IOException {
        long deadline = System.nanoTime() + wait.toNanos();
        while (true) {
            try {
                return new DatalistModelBuilder(readModels()).build(selection);
            } catch (IOException e) {
                if (System.nanoTime() >= deadline) {
                    throw e;
                }
                LOGGER.info("Content models of {} not readable yet ({}), trying again in {}", client.repositoryUrl(), e.getMessage(),
                        retryInterval);
                pause();
            }
        }
    }

    private List<M2ModelReader.M2Model> readModels() throws IOException {
        List<M2ModelReader.M2Model> models = new ArrayList<>();
        for (ModelDiff diff : client.modelsDiff(Map.of())) {
            if (!diff.isRemoved()) {
                models.add(M2ModelReader.read(client.modelXml(diff.name())));
            }
        }
        if (models.isEmpty()) {
            throw new IOException("The repository listed no content model");
        }
        return models;
    }

    private void pause() throws IOException {
        try {
            sleeper.sleep(retryInterval.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for the repository", e);
        }
    }
}
