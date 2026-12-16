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
package fr.becpg.search.indexer.admin;

import java.util.ArrayList;
import java.util.List;

/**
 * Raw figures collected for one instance before {@link StatusAssembler} derives the status. A {@code null} field means the figure could not be read.
 */
public class InstanceMetrics {

    private IndexerWatermark watermark;
    private Long dbMaxCommitTimeMs;
    private Long transactionsRemaining;
    private Long estimatedCatchUpSeconds;
    private Long deadLetterSize;
    private Long nodesInIndex;
    private Long storeSizeBytes;
    private String clusterHealth;
    private String state = IndexerStateResolver.UNKNOWN;
    private AdminJobState adminJob;
    private Long aclLagSeconds;
    private Long embeddingBacklog;
    private Long closureBacklog;
    private final List<String> errors = new ArrayList<>();

    public IndexerWatermark getWatermark() {
        return watermark;
    }

    public void setWatermark(IndexerWatermark watermark) {
        this.watermark = watermark;
    }

    public Long getDbMaxCommitTimeMs() {
        return dbMaxCommitTimeMs;
    }

    public void setDbMaxCommitTimeMs(Long dbMaxCommitTimeMs) {
        this.dbMaxCommitTimeMs = dbMaxCommitTimeMs;
    }

    public Long getTransactionsRemaining() {
        return transactionsRemaining;
    }

    public void setTransactionsRemaining(Long transactionsRemaining) {
        this.transactionsRemaining = transactionsRemaining;
    }

    public Long getEstimatedCatchUpSeconds() {
        return estimatedCatchUpSeconds;
    }

    public void setEstimatedCatchUpSeconds(Long estimatedCatchUpSeconds) {
        this.estimatedCatchUpSeconds = estimatedCatchUpSeconds;
    }

    public Long getDeadLetterSize() {
        return deadLetterSize;
    }

    public void setDeadLetterSize(Long deadLetterSize) {
        this.deadLetterSize = deadLetterSize;
    }

    public Long getNodesInIndex() {
        return nodesInIndex;
    }

    public void setNodesInIndex(Long nodesInIndex) {
        this.nodesInIndex = nodesInIndex;
    }

    public Long getStoreSizeBytes() {
        return storeSizeBytes;
    }

    public void setStoreSizeBytes(Long storeSizeBytes) {
        this.storeSizeBytes = storeSizeBytes;
    }

    public String getClusterHealth() {
        return clusterHealth;
    }

    public void setClusterHealth(String clusterHealth) {
        this.clusterHealth = clusterHealth;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public AdminJobState getAdminJob() {
        return adminJob;
    }

    public void setAdminJob(AdminJobState adminJob) {
        this.adminJob = adminJob;
    }

    /**
     * @return seconds between now and the end of the last successful ACL window, {@code null} without ACL tracker
     */
    public Long getAclLagSeconds() {
        return aclLagSeconds;
    }

    /**
     * @param aclLagSeconds seconds between now and the end of the last successful ACL window
     */
    public void setAclLagSeconds(Long aclLagSeconds) {
        this.aclLagSeconds = aclLagSeconds;
    }

    /**
     * @return the entity documents waiting for their vector, {@code null} without entity vectors
     */
    public Long getEmbeddingBacklog() {
        return embeddingBacklog;
    }

    /**
     * @param embeddingBacklog the entity documents waiting for their vector
     */
    public void setEmbeddingBacklog(Long embeddingBacklog) {
        this.embeddingBacklog = embeddingBacklog;
    }

    /**
     * @return the entities waiting in the closure backlog, {@code null} without closures
     */
    public Long getClosureBacklog() {
        return closureBacklog;
    }

    /**
     * @param closureBacklog the entities waiting in the closure backlog
     */
    public void setClosureBacklog(Long closureBacklog) {
        this.closureBacklog = closureBacklog;
    }

    public List<String> getErrors() {
        return errors;
    }

    /**
     * Records a probe failure.
     *
     * @param error the source and message of the failure
     */
    public void addError(String error) {
        errors.add(error);
    }
}
