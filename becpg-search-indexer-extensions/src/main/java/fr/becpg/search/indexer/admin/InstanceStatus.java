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

import java.util.List;

/**
 * Status of one indexed repository instance, as served by {@code GET /becpg/api/v1/status}.
 * <p>
 * {@code nodesInIndex}, {@code searchLag}, {@code errorNodes}, {@code approxTransactionsRemaining}, {@code approxTransactionsIndexingTimeRemaining} and {@code onDisk} keep the names and formats becpg-monitors reads from the Solr summary ({@code searchLag} and the remaining time as {@code "<n> s"}, {@code onDisk} in GB).
 *
 * @param id the instance id
 * @param state the scheduler state, see {@link IndexerStateResolver}
 * @param checkedAt when the figures were collected (ISO-8601)
 * @param watermarkEpochMs the trusted watermark: everything committed before it is indexed
 * @param watermark the same as ISO-8601
 * @param dbMaxCommitTimeEpochMs the commit time of the latest repository transaction
 * @param lagSeconds how far the watermark is behind the latest transaction
 * @param searchLag {@code lagSeconds} formatted for becpg-monitors
 * @param approxTransactionsRemaining the transactions committed after the watermark
 * @param approxTransactionsIndexingTimeRemaining the catch-up estimate formatted for becpg-monitors
 * @param estimatedCatchUpSeconds the catch-up estimate in seconds, from the recent lag trend
 * @param lastCycle the most recent window
 * @param deadLetterSize the entries of the dead-letter index
 * @param errorNodes the same as {@code deadLetterSize}, for becpg-monitors
 * @param nodesInIndex the documents of the node index
 * @param storeSizeBytes the store size of the node index, replicas included
 * @param onDisk the same in GB
 * @param clusterHealth green, yellow or red
 * @param outboxBacklog reserved for the outbox track, {@code null} for now
 * @param aclBacklog seconds since the end of the last successful ACL tracker window, {@code null} without ACL tracker
 * @param embeddingBacklog the entity documents waiting for their vector, {@code null} without entity vectors
 * @param adminJob the last admin job, or {@code null}
 * @param lastError the most relevant error, or {@code null}
 * @param errors every probe that failed while collecting this status
 */
public record InstanceStatus(String id, String state, String checkedAt, Long watermarkEpochMs, String watermark,
        Long dbMaxCommitTimeEpochMs, Long lagSeconds, String searchLag, Long approxTransactionsRemaining,
        String approxTransactionsIndexingTimeRemaining, Long estimatedCatchUpSeconds, LastCycle lastCycle,
        Long deadLetterSize, Long errorNodes, Long nodesInIndex, Long storeSizeBytes, Double onDisk,
        String clusterHealth, Long outboxBacklog, Long aclBacklog, Long embeddingBacklog, AdminJobState adminJob,
        String lastError, List<String> errors) {
}
