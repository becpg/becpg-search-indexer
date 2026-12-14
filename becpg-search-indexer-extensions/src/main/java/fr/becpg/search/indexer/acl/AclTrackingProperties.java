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

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the ACL change tracker, bound from {@code becpg.acl-tracking.*}.
 */
@ConfigurationProperties(prefix = AclTrackingProperties.PREFIX)
public class AclTrackingProperties {

    /** Property prefix of the tracker. */
    public static final String PREFIX = "becpg.acl-tracking";

    /** Prefix of the default watermark document id, followed by the name of the indexed index. */
    static final String WATERMARK_DOCUMENT_ID_PREFIX = "becpg-acl-watermark-";

    private boolean enabled = true;
    private boolean autoStart = true;
    private Duration pollingInterval = Duration.ofSeconds(30);
    private Duration maxPollingInterval = Duration.ofMinutes(5);
    private Duration catchUpPollingInterval = Duration.ofSeconds(1);
    private Duration overlap = Duration.ofMinutes(10);
    private Duration maxWindow = Duration.ofMinutes(30);
    private Duration initialLookback = Duration.ofHours(24);
    private int pageSize = 1000;
    private int changeSetPageSize = 1000;
    private int aclPageSize = 1000;
    private int chunkSize = 500;
    private boolean multithreaded;
    private int maxRememberedChangeSets = 20000;
    private String stateIndexName;
    private String watermarkDocumentId;

    /** @return whether the tracker beans are registered at all */
    public boolean isEnabled() {
        return enabled;
    }

    /** @param enabled whether the tracker beans are registered at all */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** @return whether the polling starts with the application context */
    public boolean isAutoStart() {
        return autoStart;
    }

    /** @param autoStart whether the polling starts with the application context */
    public void setAutoStart(boolean autoStart) {
        this.autoStart = autoStart;
    }

    /** @return delay between two polling cycles */
    public Duration getPollingInterval() {
        return pollingInterval;
    }

    /** @param pollingInterval delay between two polling cycles */
    public void setPollingInterval(Duration pollingInterval) {
        this.pollingInterval = pollingInterval;
    }

    /** @return upper bound of the delay after consecutive failures */
    public Duration getMaxPollingInterval() {
        return maxPollingInterval;
    }

    /** @param maxPollingInterval upper bound of the delay after consecutive failures */
    public void setMaxPollingInterval(Duration maxPollingInterval) {
        this.maxPollingInterval = maxPollingInterval;
    }

    /** @return pause between two windows while catching up a backlog */
    public Duration getCatchUpPollingInterval() {
        return catchUpPollingInterval;
    }

    /** @param catchUpPollingInterval pause between two windows while catching up a backlog */
    public void setCatchUpPollingInterval(Duration catchUpPollingInterval) {
        this.catchUpPollingInterval = catchUpPollingInterval;
    }

    /** @return how far before the watermark each window starts, to catch change sets committed late */
    public Duration getOverlap() {
        return overlap;
    }

    /** @param overlap how far before the watermark each window starts */
    public void setOverlap(Duration overlap) {
        this.overlap = overlap;
    }

    /** @return the longest window scanned in one job run; must exceed the overlap */
    public Duration getMaxWindow() {
        return maxWindow;
    }

    /** @param maxWindow the longest window scanned in one job run */
    public void setMaxWindow(Duration maxWindow) {
        this.maxWindow = maxWindow;
    }

    /** @return how far before now the first window starts when no watermark is stored yet */
    public Duration getInitialLookback() {
        return initialLookback;
    }

    /** @param initialLookback how far before now the first window starts when no watermark is stored yet */
    public void setInitialLookback(Duration initialLookback) {
        this.initialLookback = initialLookback;
    }

    /** @return number of node ids read from the database per page */
    public int getPageSize() {
        return pageSize;
    }

    /** @param pageSize number of node ids read from the database per page */
    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }

    /** @return number of ACL change sets read per query */
    public int getChangeSetPageSize() {
        return changeSetPageSize;
    }

    /** @param changeSetPageSize number of ACL change sets read per query */
    public void setChangeSetPageSize(int changeSetPageSize) {
        this.changeSetPageSize = changeSetPageSize;
    }

    /** @return number of ACL ids read per query */
    public int getAclPageSize() {
        return aclPageSize;
    }

    /** @param aclPageSize number of ACL ids read per query */
    public void setAclPageSize(int aclPageSize) {
        this.aclPageSize = aclPageSize;
    }

    /** @return number of nodes written per chunk (Spring Batch commit interval) */
    public int getChunkSize() {
        return chunkSize;
    }

    /** @param chunkSize number of nodes written per chunk */
    public void setChunkSize(int chunkSize) {
        this.chunkSize = chunkSize;
    }

    /** @return whether the step shares the upstream {@code reindexTaskExecutor} */
    public boolean isMultithreaded() {
        return multithreaded;
    }

    /** @param multithreaded whether the step shares the upstream {@code reindexTaskExecutor} */
    public void setMultithreaded(boolean multithreaded) {
        this.multithreaded = multithreaded;
    }

    /** @return cap of the processed change sets remembered in the watermark to avoid reprocessing them */
    public int getMaxRememberedChangeSets() {
        return maxRememberedChangeSets;
    }

    /** @param maxRememberedChangeSets cap of the processed change sets remembered in the watermark */
    public void setMaxRememberedChangeSets(int maxRememberedChangeSets) {
        this.maxRememberedChangeSets = maxRememberedChangeSets;
    }

    /**
     * Resolves the index of the watermark document: the configured one, else the upstream state index,
     * so instances isolated the upstream way ({@code alfresco.reindex.continuous.watermarkIndexName})
     * are isolated here too.
     *
     * @param upstreamStateIndex the upstream watermark index name
     * @return the index holding the ACL watermark document
     */
    public String resolveStateIndexName(String upstreamStateIndex) {
        return isBlank(stateIndexName) ? upstreamStateIndex : stateIndexName;
    }

    /**
     * Resolves the id of the watermark document: the configured one, else one derived from the indexed
     * index, so instances sharing a state index never share a watermark. The processed change set ids are
     * per-database sequences: a shared document would make an instance skip its own change sets.
     *
     * @param indexedIndexName the name of the index the instance writes
     * @return the id of the ACL watermark document
     */
    public String resolveWatermarkDocumentId(String indexedIndexName) {
        return isBlank(watermarkDocumentId) ? WATERMARK_DOCUMENT_ID_PREFIX + indexedIndexName : watermarkDocumentId;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** @return index holding the watermark document, {@code null} for the upstream state index */
    public String getStateIndexName() {
        return stateIndexName;
    }

    /** @param stateIndexName index holding the watermark document */
    public void setStateIndexName(String stateIndexName) {
        this.stateIndexName = stateIndexName;
    }

    /** @return id of the watermark document in the state index, {@code null} to derive it from the indexed index */
    public String getWatermarkDocumentId() {
        return watermarkDocumentId;
    }

    /** @param watermarkDocumentId id of the watermark document in the state index */
    public void setWatermarkDocumentId(String watermarkDocumentId) {
        this.watermarkDocumentId = watermarkDocumentId;
    }
}
