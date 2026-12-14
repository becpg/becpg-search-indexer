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

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Watermark document of the ACL tracker, stored in the state index next to the upstream
 * {@code reindexByDate-watermark}. Plain data holder serialized by the OpenSearch client.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class AclWatermark {

    /** Schema version written by this code. */
    public static final int CURRENT_SCHEMA_VERSION = 1;

    private int schemaVersion = CURRENT_SCHEMA_VERSION;
    private long lastSuccessfulFromTimeEpochMs;
    private long lastSuccessfulToTimeEpochMs;
    private long lastRunFromTimeEpochMs;
    private long lastRunToTimeEpochMs;
    private String lastRunStatus;
    private long lastRunReadCount;
    private long lastRunWriteCount;
    private long lastRunSkipCount;
    private List<ProcessedChangeSet> processedChangeSets = new ArrayList<>();
    private String updatedAt;

    /** @return schema version of the document */
    public int getSchemaVersion() {
        return schemaVersion;
    }

    /** @param schemaVersion schema version of the document */
    public void setSchemaVersion(int schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    /** @return start of the last successful window, 0 when none */
    public long getLastSuccessfulFromTimeEpochMs() {
        return lastSuccessfulFromTimeEpochMs;
    }

    /** @param lastSuccessfulFromTimeEpochMs start of the last successful window */
    public void setLastSuccessfulFromTimeEpochMs(long lastSuccessfulFromTimeEpochMs) {
        this.lastSuccessfulFromTimeEpochMs = lastSuccessfulFromTimeEpochMs;
    }

    /** @return end of the last successful window: the anchor of the next one, 0 when none */
    public long getLastSuccessfulToTimeEpochMs() {
        return lastSuccessfulToTimeEpochMs;
    }

    /** @param lastSuccessfulToTimeEpochMs end of the last successful window */
    public void setLastSuccessfulToTimeEpochMs(long lastSuccessfulToTimeEpochMs) {
        this.lastSuccessfulToTimeEpochMs = lastSuccessfulToTimeEpochMs;
    }

    /** @return start of the last attempted window */
    public long getLastRunFromTimeEpochMs() {
        return lastRunFromTimeEpochMs;
    }

    /** @param lastRunFromTimeEpochMs start of the last attempted window */
    public void setLastRunFromTimeEpochMs(long lastRunFromTimeEpochMs) {
        this.lastRunFromTimeEpochMs = lastRunFromTimeEpochMs;
    }

    /** @return end of the last attempted window */
    public long getLastRunToTimeEpochMs() {
        return lastRunToTimeEpochMs;
    }

    /** @param lastRunToTimeEpochMs end of the last attempted window */
    public void setLastRunToTimeEpochMs(long lastRunToTimeEpochMs) {
        this.lastRunToTimeEpochMs = lastRunToTimeEpochMs;
    }

    /** @return Spring Batch status of the last run */
    public String getLastRunStatus() {
        return lastRunStatus;
    }

    /** @param lastRunStatus Spring Batch status of the last run */
    public void setLastRunStatus(String lastRunStatus) {
        this.lastRunStatus = lastRunStatus;
    }

    /** @return nodes read by the last run */
    public long getLastRunReadCount() {
        return lastRunReadCount;
    }

    /** @param lastRunReadCount nodes read by the last run */
    public void setLastRunReadCount(long lastRunReadCount) {
        this.lastRunReadCount = lastRunReadCount;
    }

    /** @return nodes written by the last run */
    public long getLastRunWriteCount() {
        return lastRunWriteCount;
    }

    /** @param lastRunWriteCount nodes written by the last run */
    public void setLastRunWriteCount(long lastRunWriteCount) {
        this.lastRunWriteCount = lastRunWriteCount;
    }

    /** @return nodes skipped by the last run */
    public long getLastRunSkipCount() {
        return lastRunSkipCount;
    }

    /** @param lastRunSkipCount nodes skipped by the last run */
    public void setLastRunSkipCount(long lastRunSkipCount) {
        this.lastRunSkipCount = lastRunSkipCount;
    }

    /** @return change sets already processed that the next windows still overlap */
    public List<ProcessedChangeSet> getProcessedChangeSets() {
        return processedChangeSets;
    }

    /** @param processedChangeSets change sets already processed that the next windows still overlap */
    public void setProcessedChangeSets(List<ProcessedChangeSet> processedChangeSets) {
        this.processedChangeSets = processedChangeSets == null ? new ArrayList<>() : processedChangeSets;
    }

    /** @return ISO-8601 time of the last write */
    public String getUpdatedAt() {
        return updatedAt;
    }

    /** @param updatedAt ISO-8601 time of the last write */
    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * A change set already processed, kept while it can still fall in a window.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ProcessedChangeSet {

        private long id;
        private long commitTimeMs;

        /** Creates an empty entry, for deserialization. */
        public ProcessedChangeSet() {
        }

        /**
         * @param id change set id
         * @param commitTimeMs commit time of the change set
         */
        public ProcessedChangeSet(long id, long commitTimeMs) {
            this.id = id;
            this.commitTimeMs = commitTimeMs;
        }

        /** @return change set id */
        public long getId() {
            return id;
        }

        /** @param id change set id */
        public void setId(long id) {
            this.id = id;
        }

        /** @return commit time of the change set */
        public long getCommitTimeMs() {
            return commitTimeMs;
        }

        /** @param commitTimeMs commit time of the change set */
        public void setCommitTimeMs(long commitTimeMs) {
            this.commitTimeMs = commitTimeMs;
        }
    }
}
