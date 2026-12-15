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

import java.time.Instant;
import java.util.Optional;

/**
 * Mutable state of one registry entry inside the {@link InstanceLifecycleManager}. A changed entry gets a new slot, so a slot always describes one definition. Thread-safe.
 */
final class InstanceSlot {

    private final InstanceDefinition definition;
    private InstanceState state = InstanceState.STARTING;
    private RunningInstance running;
    private String lastError;
    private int failedAttempts;
    private Instant nextRetryAt;

    InstanceSlot(InstanceDefinition definition) {
        this.definition = definition;
    }

    InstanceDefinition definition() {
        return definition;
    }

    synchronized InstanceState state() {
        return state;
    }

    synchronized Optional<RunningInstance> running() {
        return state == InstanceState.RUNNING ? Optional.ofNullable(running) : Optional.empty();
    }

    synchronized void markStarting() {
        state = InstanceState.STARTING;
    }

    synchronized void markRunning(RunningInstance instance) {
        running = instance;
        state = InstanceState.RUNNING;
        lastError = null;
        failedAttempts = 0;
        nextRetryAt = null;
    }

    synchronized void markFailed(String error, Instant retryAt) {
        state = InstanceState.FAILED_TO_START;
        lastError = error;
        failedAttempts++;
        nextRetryAt = retryAt;
    }

    /**
     * Marks the slot as stopping and hands over its child, if any.
     *
     * @return the child to close
     */
    synchronized Optional<RunningInstance> markStopping() {
        state = InstanceState.STOPPING;
        RunningInstance instance = running;
        running = null;
        return Optional.ofNullable(instance);
    }

    synchronized int failedAttempts() {
        return failedAttempts;
    }

    synchronized boolean isRetryDue(Instant now) {
        return state == InstanceState.FAILED_TO_START && nextRetryAt != null && !now.isBefore(nextRetryAt);
    }

    synchronized InstanceView view() {
        return new InstanceView(definition.id(), state, definition.indices().content(), definition.repository().url(),
                lastError, failedAttempts, nextRetryAt == null ? null : nextRetryAt.toString());
    }
}
