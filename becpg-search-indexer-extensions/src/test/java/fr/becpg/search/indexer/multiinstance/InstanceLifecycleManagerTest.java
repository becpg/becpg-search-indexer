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

import static fr.becpg.search.indexer.multiinstance.InstanceTestDefinitions.definition;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class InstanceLifecycleManagerTest {

    private final RecordingFactory factory = new RecordingFactory();
    private final MovableClock clock = new MovableClock();
    private final InstanceLifecycleManager manager = new InstanceLifecycleManager(factory, new DirectExecutorService(),
            new InstanceLifecycleManager.LifecycleSettings(
                    new StartRetryPolicy(Duration.ofMinutes(1), Duration.ofMinutes(30)), Duration.ofSeconds(1)),
            clock);

    @Test
    void startsEveryEntry() {
        manager.accept(registry(definition("inst1"), definition("inst2")));

        assertThat(factory.started).containsExactly("inst1", "inst2");
        assertThat(manager.instances()).extracting(InstanceView::state).containsOnly(InstanceState.RUNNING);
        assertThat(manager.running("inst1")).isPresent();
    }

    @Test
    void restartsOnlyTheChangedEntryAndStopsTheRemovedOne() {
        manager.accept(registry(definition("kept"), definition("changed"), definition("removed")));
        RecordingInstance firstChanged = factory.instances.get("changed");

        manager.accept(registry(definition("kept"), definition("changed", "new", Map.of())));

        assertThat(factory.started).containsExactly("kept", "changed", "removed", "changed");
        assertThat(firstChanged.closed).isTrue();
        assertThat(factory.instances.get("removed").closed).isTrue();
        assertThat(factory.instances.get("kept").closed).isFalse();
        assertThat(manager.instances()).extracting(InstanceView::id).containsExactly("kept", "changed");
    }

    @Test
    void retriesAFailedStartAfterTheDelay() {
        factory.failing.add("inst1");
        manager.accept(registry(definition("inst1")));
        InstanceView failed = manager.instance("inst1").orElseThrow();
        assertThat(failed.state()).isEqualTo(InstanceState.FAILED_TO_START);
        assertThat(failed.lastError()).isEqualTo("IllegalStateException");
        assertThat(manager.running("inst1")).isEmpty();

        manager.accept(registry(definition("inst1")));
        assertThat(factory.started).containsExactly("inst1");

        factory.failing.clear();
        clock.advance(Duration.ofMinutes(1));
        manager.accept(registry(definition("inst1")));
        assertThat(factory.started).containsExactly("inst1", "inst1");
        assertThat(manager.instance("inst1").orElseThrow().state()).isEqualTo(InstanceState.RUNNING);
    }

    @Test
    void stopsEveryChildAtShutdown() {
        manager.accept(registry(definition("inst1")));

        manager.shutdown();

        assertThat(factory.instances.get("inst1").closed).isTrue();
        assertThat(manager.instances()).isEmpty();
    }

    private static InstanceRegistry registry(InstanceDefinition... definitions) {
        return new InstanceRegistry(List.of(definitions), List.of());
    }

    private static final class RecordingFactory implements InstanceContextFactory {

        private final List<String> started = new ArrayList<>();
        private final Set<String> failing = new HashSet<>();
        private final Map<String, RecordingInstance> instances = new HashMap<>();

        @Override
        public RunningInstance start(InstanceDefinition definition) {
            started.add(definition.id());
            if (failing.contains(definition.id())) {
                throw new IllegalStateException("cannot start");
            }
            RecordingInstance instance = new RecordingInstance();
            instances.put(definition.id(), instance);
            return instance;
        }
    }

    private static final class RecordingInstance implements RunningInstance {

        private boolean closed;

        @Override
        public <T> Optional<T> bean(Class<T> type) {
            return Optional.empty();
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private static final class MovableClock extends Clock {

        private Instant now = Instant.parse("2026-12-15T10:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /**
     * Runs every task in the calling thread, so the tests see the result of each operation at once.
     */
    private static final class DirectExecutorService extends AbstractExecutorService {

        private boolean shutdown;

        @Override
        public void execute(Runnable command) {
            command.run();
        }

        @Override
        public void shutdown() {
            shutdown = true;
        }

        @Override
        public List<Runnable> shutdownNow() {
            shutdown = true;
            return List.of();
        }

        @Override
        public boolean isShutdown() {
            return shutdown;
        }

        @Override
        public boolean isTerminated() {
            return shutdown;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return true;
        }
    }
}
