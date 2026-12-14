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

/**
 * State of the last admin job (reindex-from or replay-dlq) launched from the admin API.
 *
 * @param action the action that launched the job
 * @param status {@value #RUNNING}, {@value #COMPLETED} or {@value #FAILED}
 * @param startedAtEpochMs when the job was submitted
 * @param finishedAtEpochMs when the job ended, or {@code null} while running
 * @param message the batch status or failure message
 */
public record AdminJobState(String action, String status, long startedAtEpochMs, Long finishedAtEpochMs,
        String message) {

    /** The job is queued or running. */
    public static final String RUNNING = "RUNNING";

    /** The job ended with batch status COMPLETED. */
    public static final String COMPLETED = "COMPLETED";

    /** The job ended with another status or threw. */
    public static final String FAILED = "FAILED";

    /**
     * Tells whether the job is still running.
     *
     * @return {@code true} while running
     */
    public boolean isRunning() {
        return RUNNING.equals(status);
    }

    /**
     * Builds the final state of this job.
     *
     * @param finalStatus {@value #COMPLETED} or {@value #FAILED}
     * @param finishedAt the end time in epoch milliseconds
     * @param finalMessage the outcome message
     * @return the finished state
     */
    public AdminJobState finish(String finalStatus, long finishedAt, String finalMessage) {
        return new AdminJobState(action, finalStatus, startedAtEpochMs, finishedAt, finalMessage);
    }
}
