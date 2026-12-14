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

import java.lang.reflect.Method;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.SmartLifecycle;
import org.springframework.util.ReflectionUtils;

/**
 * Looks up the beans of the upstream batch indexing application by name.
 * <p>
 * Jobs are launched through {@link JobLauncher} like the upstream {@code ContinuousReindexingService} does, although Spring Batch 6 deprecates it, so that admin jobs follow the same proven path.
 * <p>
 * The application module depends on this extension jar, so the extension cannot compile against {@code ContinuousReindexingService} or {@code ContinuousReindexingMonitor}. They are reached through the Spring interfaces they implement ({@link SmartLifecycle}, {@link HealthIndicator}); every lookup is lazy and optional so a one-shot run (where the continuous beans are absent) still serves the status.
 */
@SuppressWarnings("removal")
public class UpstreamIndexerBridge {

    /** Bean name of {@code ContinuousReindexingService}. */
    public static final String CONTINUOUS_SERVICE_BEAN = "continuousReindexingService";

    /** Bean name of {@code ContinuousReindexingMonitor}. */
    public static final String MONITOR_BEAN = "continuousReindexingMonitor";

    /** Bean name of the time window job used by the continuous service. */
    public static final String REINDEX_BY_DATE_JOB_BEAN = "reindexByDateJob";

    /** Spring Batch name of the time window job. */
    public static final String REINDEX_BY_DATE_JOB_NAME = "reindexByDate";

    /** Bean name of the dead-letter drain job. */
    public static final String REINDEX_DLQ_JOB_BEAN = "reindexDlqJob";

    private static final Logger LOGGER = LoggerFactory.getLogger(UpstreamIndexerBridge.class);
    private static final String RECORD_ACTIVITY_METHOD = "recordActivity";
    private static final String NOTIFY_JOB_START_METHOD = "notifyJobStart";
    private static final String NOTIFY_JOB_SUCCESS_METHOD = "notifyJobSuccess";
    private static final String NOTIFY_JOB_END_METHOD = "notifyJobEnd";
    private static final String JOB_LAUNCHER_BEAN = "jobLauncher";
    private static final String JOB_OPERATOR_BEAN = "jobOperator";
    private static final String JOB_REPOSITORY_BEAN = "jobRepository";

    private final ListableBeanFactory beanFactory;

    /**
     * Creates the bridge.
     *
     * @param beanFactory the application bean factory
     */
    public UpstreamIndexerBridge(ListableBeanFactory beanFactory) {
        this.beanFactory = beanFactory;
    }

    /**
     * Returns the continuous reindexing scheduler.
     *
     * @return the scheduler, or empty in one-shot mode
     */
    public Optional<SmartLifecycle> continuousService() {
        return bean(CONTINUOUS_SERVICE_BEAN, SmartLifecycle.class);
    }

    /**
     * Returns the liveness monitor of the continuous scheduler.
     *
     * @return the monitor, or empty in one-shot mode
     */
    public Optional<HealthIndicator> monitor() {
        return bean(MONITOR_BEAN, HealthIndicator.class);
    }

    /**
     * Returns a batch job by bean name.
     *
     * @param beanName the bean name
     * @return the job, or empty when the application does not define it
     */
    public Optional<Job> job(String beanName) {
        return bean(beanName, Job.class);
    }

    /**
     * Returns the job launcher of the application.
     *
     * @return the launcher, or empty when none is defined
     */
    public Optional<JobLauncher> jobLauncher() {
        return bean(JOB_LAUNCHER_BEAN, JobLauncher.class)
                .or(() -> bean(JOB_OPERATOR_BEAN, JobLauncher.class))
                .or(() -> uniqueBean(JobLauncher.class));
    }

    /**
     * Returns the batch job repository.
     *
     * @return the repository, or empty when none is defined
     */
    public Optional<JobRepository> jobRepository() {
        return bean(JOB_REPOSITORY_BEAN, JobRepository.class).or(() -> uniqueBean(JobRepository.class));
    }

    /**
     * Ticks the monitor heartbeat so that a deliberate pause is not reported as a stuck scheduler by the liveness probe.
     * <p>
     * {@code recordActivity()} is a public method of the monitor that its health interface does not expose, hence the reflective call.
     */
    public void recordMonitorActivity() {
        invokeMonitor(RECORD_ACTIVITY_METHOD);
    }

    /**
     * Tells the monitor, and through it the {@code ReindexCycleListener}s (cascade sweep), that a time window job starts, as the continuous scheduler does before each cycle.
     */
    public void notifyMonitorJobStart() {
        invokeMonitor(NOTIFY_JOB_START_METHOD);
    }

    /**
     * Tells the monitor that the time window job completed, so the cascades collected during the job are swept.
     */
    public void notifyMonitorJobSuccess() {
        invokeMonitor(NOTIFY_JOB_SUCCESS_METHOD);
    }

    /**
     * Tells the monitor that the time window job ended, whatever its outcome.
     */
    public void notifyMonitorJobEnd() {
        invokeMonitor(NOTIFY_JOB_END_METHOD);
    }

    /**
     * Tells whether a time window job execution is running, started by the scheduler or by an admin job.
     *
     * @return {@code true} while a {@code reindexByDate} execution runs
     */
    public boolean isWindowRunning() {
        return jobRepository()
                .map(repository -> !repository.findRunningJobExecutions(REINDEX_BY_DATE_JOB_NAME).isEmpty())
                .orElse(false);
    }

    private void invokeMonitor(String methodName) {
        Optional<HealthIndicator> monitor = monitor();
        if (monitor.isEmpty()) {
            return;
        }
        Method method = ReflectionUtils.findMethod(monitor.get().getClass(), methodName);
        if (method == null) {
            LOGGER.warn("Monitor {} has no {}() method", monitor.get().getClass().getName(), methodName);
            return;
        }
        ReflectionUtils.invokeMethod(method, monitor.get());
    }

    private <T> Optional<T> bean(String name, Class<T> type) {
        if (!beanFactory.containsBean(name) || !beanFactory.isTypeMatch(name, type)) {
            return Optional.empty();
        }
        return Optional.of(beanFactory.getBean(name, type));
    }

    private <T> Optional<T> uniqueBean(Class<T> type) {
        return Optional.ofNullable(beanFactory.getBeanProvider(type).getIfUnique());
    }
}
