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
 * Where {@link StatusService} reads its figures from.
 *
 * @param watermarkReader the watermark document
 * @param searchEngine the OpenSearch cluster and indices
 * @param database the repository database
 * @param upstream the upstream scheduler and monitor
 * @param jobRunner the admin job state
 * @param aclTracker the ACL change tracker, {@link AclTrackerView#NONE} when there is none
 * @param embedding the embedding worker, {@link EmbeddingBacklogView#NONE} when the entity vectors are disabled
 */
public record StatusSources(WatermarkReader watermarkReader, SearchEngineProbe searchEngine,
        RepositoryDatabaseProbe database, UpstreamIndexerBridge upstream, AdminJobRunner jobRunner,
        AclTrackerView aclTracker, EmbeddingBacklogView embedding) {

    /**
     * Sources without entity vectors.
     *
     * @param watermarkReader the watermark document
     * @param searchEngine the OpenSearch cluster and indices
     * @param database the repository database
     * @param upstream the upstream scheduler and monitor
     * @param jobRunner the admin job state
     * @param aclTracker the ACL change tracker, {@link AclTrackerView#NONE} when there is none
     */
    public StatusSources(WatermarkReader watermarkReader, SearchEngineProbe searchEngine, RepositoryDatabaseProbe database,
            UpstreamIndexerBridge upstream, AdminJobRunner jobRunner, AclTrackerView aclTracker) {
        this(watermarkReader, searchEngine, database, upstream, jobRunner, aclTracker, EmbeddingBacklogView.NONE);
    }

    /**
     * Sources without ACL tracker.
     *
     * @param watermarkReader the watermark document
     * @param searchEngine the OpenSearch cluster and indices
     * @param database the repository database
     * @param upstream the upstream scheduler and monitor
     * @param jobRunner the admin job state
     */
    public StatusSources(WatermarkReader watermarkReader, SearchEngineProbe searchEngine, RepositoryDatabaseProbe database,
            UpstreamIndexerBridge upstream, AdminJobRunner jobRunner) {
        this(watermarkReader, searchEngine, database, upstream, jobRunner, AclTrackerView.NONE);
    }
}
