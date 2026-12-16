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
package fr.becpg.search.indexer.acl;

import org.springframework.batch.core.BatchStatus;

/**
 * Outcome of one {@code becpgAclReindex} job run.
 * <p>
 * Every node of an ACL window matters for security, so a window counts as processed only when the job
 * completed with no skipped item and no document the search engine refused: a job that completed by
 * skipping a read, process or write failure, or whose writer only reported per-document failures,
 * leaves permissions behind and must be retried.
 *
 * @param status final job status
 * @param readCount nodes read
 * @param writeCount nodes written
 * @param skipCount nodes skipped
 * @param writeFailures documents the search engine refused during the run
 * @param failureSummary failure messages, empty when the run completed
 */
public record AclReindexRunResult(BatchStatus status, long readCount, long writeCount, long skipCount, long writeFailures,
        String failureSummary) {

    /**
     * A result with no write failure counted yet.
     *
     * @param status final job status
     * @param readCount nodes read
     * @param writeCount nodes written
     * @param skipCount nodes skipped
     * @param failureSummary failure messages, empty when the run completed
     */
    public AclReindexRunResult(BatchStatus status, long readCount, long writeCount, long skipCount, String failureSummary) {
        this(status, readCount, writeCount, skipCount, 0, failureSummary);
    }

    /**
     * @param failures documents the search engine refused during the run
     * @return this result carrying the write failures
     */
    public AclReindexRunResult withWriteFailures(long failures) {
        return new AclReindexRunResult(status, readCount, writeCount, skipCount, failures, failureSummary);
    }

    /**
     * @return whether the window can be considered processed: completed, nothing skipped, nothing refused
     */
    public boolean completed() {
        return status == BatchStatus.COMPLETED && skipCount == 0 && writeFailures == 0;
    }

    /**
     * @return why the window is not processed, for the logs and the status API
     */
    public String incompleteReason() {
        if (status != BatchStatus.COMPLETED) {
            return "ended " + status + ": " + failureSummary;
        }
        if (skipCount > 0) {
            return skipCount + " items skipped";
        }
        return writeFailures + " documents refused by the search engine";
    }
}
