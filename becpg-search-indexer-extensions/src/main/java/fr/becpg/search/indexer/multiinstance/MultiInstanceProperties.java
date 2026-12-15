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

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the multi-instance process ({@code becpg.indexer.multi-instance.*}), read by {@link BecpgMultiInstanceIndexerApp} only: the single-instance application ignores them.
 */
@ConfigurationProperties(prefix = MultiInstanceProperties.PREFIX)
public class MultiInstanceProperties {

    /** Property prefix. */
    public static final String PREFIX = "becpg.indexer.multi-instance";

    private String registryFile = "/etc/becpg-indexer/instances.yaml";
    private Duration pollInterval = Duration.ofSeconds(30);
    private int startParallelism = 4;
    private String childApplicationClass = "org.alfresco.elasticsearch.batchindexing.BatchIndexingApp";
    private String defaultInstance = "";
    private Duration startRetryInitialDelay = Duration.ofMinutes(1);
    private Duration startRetryMaxDelay = Duration.ofMinutes(30);
    private Duration stopTimeout = Duration.ofMinutes(2);

    /**
     * @return the registry file (YAML)
     */
    public String getRegistryFile() {
        return registryFile;
    }

    /**
     * @param registryFile the registry file (YAML)
     */
    public void setRegistryFile(String registryFile) {
        this.registryFile = registryFile;
    }

    /**
     * @return the delay between two reads of the registry file
     */
    public Duration getPollInterval() {
        return pollInterval;
    }

    /**
     * @param pollInterval the delay between two reads of the registry file
     */
    public void setPollInterval(Duration pollInterval) {
        this.pollInterval = pollInterval;
    }

    /**
     * @return how many children start or stop at the same time
     */
    public int getStartParallelism() {
        return startParallelism;
    }

    /**
     * @param startParallelism how many children start or stop at the same time
     */
    public void setStartParallelism(int startParallelism) {
        this.startParallelism = startParallelism;
    }

    /**
     * @return the fully qualified name of the single-instance application started for each instance
     */
    public String getChildApplicationClass() {
        return childApplicationClass;
    }

    /**
     * @param childApplicationClass the fully qualified name of the single-instance application started for each instance
     */
    public void setChildApplicationClass(String childApplicationClass) {
        this.childApplicationClass = childApplicationClass;
    }

    /**
     * @return the instance served by the endpoints without instance id ({@code /await}, {@code /poke}, {@code /actions}); blank means the only instance when there is exactly one
     */
    public String getDefaultInstance() {
        return defaultInstance;
    }

    /**
     * @param defaultInstance the instance served by the endpoints without instance id
     */
    public void setDefaultInstance(String defaultInstance) {
        this.defaultInstance = defaultInstance;
    }

    /**
     * @return the delay before the first new start of a child that failed to start
     */
    public Duration getStartRetryInitialDelay() {
        return startRetryInitialDelay;
    }

    /**
     * @param startRetryInitialDelay the delay before the first new start of a child that failed to start
     */
    public void setStartRetryInitialDelay(Duration startRetryInitialDelay) {
        this.startRetryInitialDelay = startRetryInitialDelay;
    }

    /**
     * @return the longest delay between two starts of a failing child
     */
    public Duration getStartRetryMaxDelay() {
        return startRetryMaxDelay;
    }

    /**
     * @param startRetryMaxDelay the longest delay between two starts of a failing child
     */
    public void setStartRetryMaxDelay(Duration startRetryMaxDelay) {
        this.startRetryMaxDelay = startRetryMaxDelay;
    }

    /**
     * @return how long the process waits for its children to close at shutdown
     */
    public Duration getStopTimeout() {
        return stopTimeout;
    }

    /**
     * @param stopTimeout how long the process waits for its children to close at shutdown
     */
    public void setStopTimeout(Duration stopTimeout) {
        this.stopTimeout = stopTimeout;
    }
}
