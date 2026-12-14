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
package fr.becpg.search.indexer.acl;

import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.step.StepExecution;

/**
 * Launches the {@code becpgAclReindex} job on a window and summarizes its execution.
 */
public class AclReindexJobLauncher {

    /** Job parameter: inclusive start of the window, epoch milliseconds. */
    public static final String FROM_TIME_PARAMETER = "fromTime";
    /** Job parameter: exclusive end of the window, epoch milliseconds. */
    public static final String TO_TIME_PARAMETER = "toTime";

    private static final String RUN_ID_PARAMETER = "run.id";
    private static final String NO_DETAILS = "no details";
    private static final String MESSAGE_SEPARATOR = "; ";

    private final JobLauncher jobLauncher;
    private final Job job;
    private final AtomicLong runSequence = new AtomicLong(System.currentTimeMillis());

    /**
     * @param jobLauncher Spring Batch launcher
     * @param job the {@code becpgAclReindex} job
     */
    public AclReindexJobLauncher(JobLauncher jobLauncher, Job job) {
        this.jobLauncher = jobLauncher;
        this.job = job;
    }

    /**
     * Runs the job synchronously on a window.
     *
     * @param window commit-time window of the ACL change sets
     * @return the outcome
     * @throws AclTrackingException if the job cannot be launched
     */
    public AclReindexRunResult launch(AclChangeWindow window) {
        JobParameters parameters = new JobParametersBuilder()
                .addLong(FROM_TIME_PARAMETER, window.fromEpochMs())
                .addLong(TO_TIME_PARAMETER, window.toEpochMs())
                .addLong(RUN_ID_PARAMETER, runSequence.incrementAndGet())
                .toJobParameters();
        try {
            return summarize(jobLauncher.run(job, parameters));
        } catch (Exception e) {
            throw new AclTrackingException("Cannot launch ACL reindex job for " + window, e);
        }
    }

    static AclReindexRunResult summarize(JobExecution execution) {
        long read = 0;
        long write = 0;
        long skip = 0;
        for (StepExecution step : execution.getStepExecutions()) {
            read += step.getReadCount();
            write += step.getWriteCount();
            skip += step.getSkipCount();
        }
        return new AclReindexRunResult(execution.getStatus(), read, write, skip, failureSummary(execution));
    }

    private static String failureSummary(JobExecution execution) {
        String messages = execution.getAllFailureExceptions().stream()
                .map(Throwable::getMessage)
                .collect(Collectors.joining(MESSAGE_SEPARATOR));
        return messages.isEmpty() && execution.getStatus() != BatchStatus.COMPLETED ? NO_DETAILS : messages;
    }
}
