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

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Read-only view of the upstream watermark document ({@code WatermarkDocument}) stored in the state index.
 * <p>
 * {@code lastSuccessfulToTimeEpochMs} is the trusted anchor: every transaction committed before it has been indexed by a completed {@code reindexByDate} window. The other fields describe the most recent run, successful or not.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class IndexerWatermark {

    private long lastSuccessfulToTimeEpochMs;
    private long lastRunFromTimeEpochMs;
    private long lastRunToTimeEpochMs;
    private String lastRunStatus;
    private long lastRunReadCount;
    private long lastRunWriteCount;
    private long lastRunSkipCount;
    private long lastRunFilterCount;
    private String updatedAt;

    public long getLastSuccessfulToTimeEpochMs() {
        return lastSuccessfulToTimeEpochMs;
    }

    public void setLastSuccessfulToTimeEpochMs(long lastSuccessfulToTimeEpochMs) {
        this.lastSuccessfulToTimeEpochMs = lastSuccessfulToTimeEpochMs;
    }

    public long getLastRunFromTimeEpochMs() {
        return lastRunFromTimeEpochMs;
    }

    public void setLastRunFromTimeEpochMs(long lastRunFromTimeEpochMs) {
        this.lastRunFromTimeEpochMs = lastRunFromTimeEpochMs;
    }

    public long getLastRunToTimeEpochMs() {
        return lastRunToTimeEpochMs;
    }

    public void setLastRunToTimeEpochMs(long lastRunToTimeEpochMs) {
        this.lastRunToTimeEpochMs = lastRunToTimeEpochMs;
    }

    public String getLastRunStatus() {
        return lastRunStatus;
    }

    public void setLastRunStatus(String lastRunStatus) {
        this.lastRunStatus = lastRunStatus;
    }

    public long getLastRunReadCount() {
        return lastRunReadCount;
    }

    public void setLastRunReadCount(long lastRunReadCount) {
        this.lastRunReadCount = lastRunReadCount;
    }

    public long getLastRunWriteCount() {
        return lastRunWriteCount;
    }

    public void setLastRunWriteCount(long lastRunWriteCount) {
        this.lastRunWriteCount = lastRunWriteCount;
    }

    public long getLastRunSkipCount() {
        return lastRunSkipCount;
    }

    public void setLastRunSkipCount(long lastRunSkipCount) {
        this.lastRunSkipCount = lastRunSkipCount;
    }

    public long getLastRunFilterCount() {
        return lastRunFilterCount;
    }

    public void setLastRunFilterCount(long lastRunFilterCount) {
        this.lastRunFilterCount = lastRunFilterCount;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }
}
