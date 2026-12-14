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

/**
 * Snapshot of the ACL tracker, for the JSON status API and the await API.
 *
 * @param running whether the polling is scheduled
 * @param lastSuccessfulToEpochMs ACL changes committed before this time are indexed (minus the commit
 *        lag the overlap absorbs); 0 before the first successful window
 * @param lastRunFromEpochMs start of the last attempted window, 0 when none
 * @param lastRunToEpochMs end of the last attempted window, 0 when none
 * @param lastRunStatus Spring Batch status of the last run, {@code null} when none
 * @param lastRunReadCount nodes read by the last run
 * @param lastRunWriteCount nodes written by the last run
 * @param consecutiveFailures failed cycles in a row, 0 when healthy
 * @param lastError message of the last failure, {@code null} when the last cycle succeeded
 * @param lastCycleEndEpochMs end of the last cycle, 0 before the first one
 * @param writeFailureCount documents that failed to be written since start-up
 */
public record AclTrackingStatus(boolean running, long lastSuccessfulToEpochMs, long lastRunFromEpochMs, long lastRunToEpochMs,
        String lastRunStatus, long lastRunReadCount, long lastRunWriteCount, int consecutiveFailures, String lastError,
        long lastCycleEndEpochMs, long writeFailureCount) {
}
