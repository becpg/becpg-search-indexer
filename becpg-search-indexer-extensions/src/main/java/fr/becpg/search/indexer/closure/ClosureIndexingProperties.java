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

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the pre-computed closures ({@code becpg.closure.*}): where-used, collections and specifications written on the entity documents.
 */
@ConfigurationProperties(prefix = ClosureIndexingProperties.PREFIX)
public class ClosureIndexingProperties {

    /** Property prefix of the closure settings. */
    public static final String PREFIX = "becpg.closure";

    private static final int DEFAULT_CASCADE_LIMIT = 10_000;
    private static final int DEFAULT_BACKLOG_LOOKUP_LIMIT = 200_000;
    private static final String DEFAULT_BACKLOG_INDEX = "becpg-closure-backlog";
    private static final Duration DEFAULT_BACKLOG_DRAIN_INTERVAL = Duration.ofSeconds(30);

    private boolean enabled;
    private int cascadeLimit = DEFAULT_CASCADE_LIMIT;
    private int backlogLookupLimit = DEFAULT_BACKLOG_LOOKUP_LIMIT;
    private String backlogIndex = DEFAULT_BACKLOG_INDEX;
    private Duration backlogDrainInterval = DEFAULT_BACKLOG_DRAIN_INTERVAL;

    /**
     * @return whether the closure fields are written
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * @param enabled whether the closure fields are written
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * @return the maximum number of entities a cycle updates because something they use or reference changed
     */
    public int getCascadeLimit() {
        return cascadeLimit;
    }

    /**
     * @param cascadeLimit the maximum number of entities a cycle updates because something they use or reference changed
     */
    public void setCascadeLimit(int cascadeLimit) {
        this.cascadeLimit = cascadeLimit;
    }

    /**
     * @return the maximum number of entities one cascade lookup returns, whatever the budget left; beyond, the entities are neither updated nor queued
     */
    public int getBacklogLookupLimit() {
        return backlogLookupLimit;
    }

    /**
     * @param backlogLookupLimit the maximum number of entities one cascade lookup returns
     */
    public void setBacklogLookupLimit(int backlogLookupLimit) {
        this.backlogLookupLimit = backlogLookupLimit;
    }

    /**
     * @return the name of the index holding the closure backlog, shared by the instances of a cluster
     */
    public String getBacklogIndex() {
        return backlogIndex;
    }

    /**
     * @param backlogIndex the name of the index holding the closure backlog
     */
    public void setBacklogIndex(String backlogIndex) {
        this.backlogIndex = backlogIndex;
    }

    /**
     * @return the delay between two runs of the closure backlog drainer
     */
    public Duration getBacklogDrainInterval() {
        return backlogDrainInterval;
    }

    /**
     * @param backlogDrainInterval the delay between two runs of the closure backlog drainer
     */
    public void setBacklogDrainInterval(Duration backlogDrainInterval) {
        this.backlogDrainInterval = backlogDrainInterval;
    }

    /**
     * @return the entries one drainer run recomputes: the cascade limit, or its default when the cascade limit is 0
     */
    public int getBacklogDrainBatchSize() {
        return cascadeLimit > 0 ? cascadeLimit : DEFAULT_CASCADE_LIMIT;
    }
}
