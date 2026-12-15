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
package fr.becpg.search.indexer.admin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.util.ReflectionUtils;

/**
 * {@link CycleScheduler} over the private internals of the upstream {@code ContinuousReindexingService}: its single thread {@value #SCHEDULER_FIELD} and its package-private {@value #RUN_CYCLE_METHOD}().
 * <p>
 * The upstream service exposes no way to run a cycle now. Its public lifecycle could (a {@code stop()} then {@code start()} schedules a cycle at once), but it would race the pause of the admin API and the failure backoff, which reschedules from the scheduler thread, and could leave two periodic tasks behind. Launching the job from here instead would run two windows at once and break the optimistic concurrency guard of the watermark, which terminates the JVM. Queuing {@value #RUN_CYCLE_METHOD}() on the service's own thread keeps every guarantee of the scheduled cycles. When an upstream upgrade renames these members, {@link #of} returns empty and the indexer simply keeps its polling delay.
 */
public final class ReflectiveCycleScheduler implements CycleScheduler {

    /** Name of the single thread executor field of {@code ContinuousReindexingService}. */
    public static final String SCHEDULER_FIELD = "scheduler";

    /** Name of the cycle method of {@code ContinuousReindexingService}. */
    public static final String RUN_CYCLE_METHOD = "runCycleSafe";

    private static final Logger LOGGER = LoggerFactory.getLogger(ReflectiveCycleScheduler.class);

    private final SmartLifecycle service;
    private final ScheduledExecutorService executor;
    private final Method runCycle;

    private ReflectiveCycleScheduler(SmartLifecycle service, ScheduledExecutorService executor, Method runCycle) {
        this.service = service;
        this.executor = executor;
        this.runCycle = runCycle;
    }

    /**
     * Binds to the internals of the continuous service.
     *
     * @param service the upstream {@code ContinuousReindexingService}
     * @return the scheduler, or empty when the service has not the expected members
     */
    public static Optional<CycleScheduler> of(SmartLifecycle service) {
        Field field = ReflectionUtils.findField(service.getClass(), SCHEDULER_FIELD, ScheduledExecutorService.class);
        Method method = ReflectionUtils.findMethod(service.getClass(), RUN_CYCLE_METHOD);
        if (field == null || method == null) {
            LOGGER.warn("{} has no {} field or {}() method: index waits will not trigger a cycle",
                    service.getClass().getName(), SCHEDULER_FIELD, RUN_CYCLE_METHOD);
            return Optional.empty();
        }
        ReflectionUtils.makeAccessible(field);
        ReflectionUtils.makeAccessible(method);
        ScheduledExecutorService executor = (ScheduledExecutorService) ReflectionUtils.getField(field, service);
        return Optional.of(new ReflectiveCycleScheduler(service, executor, method));
    }

    @Override
    public boolean isActive() {
        return service.isRunning();
    }

    @Override
    public void submit(Runnable task) {
        executor.execute(task);
    }

    @Override
    public void runCycle() {
        ReflectionUtils.invokeMethod(runCycle, service);
    }
}
