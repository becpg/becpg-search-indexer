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
 * What {@link AwaitService} reads and refreshes.
 *
 * @param watermarkReader the watermark document
 * @param searchEngine the OpenSearch probe used to refresh the node index
 * @param statusService the status, for the lag reported on timeout
 * @param contentIndex the node index name
 * @param aclTracker the ACL tracker, {@link AclTrackerView#NONE} when there is none
 * @param cycleTrigger runs a continuous indexing cycle now, {@link CycleTrigger#NONE} when there is none
 */
public record AwaitSources(WatermarkReader watermarkReader, SearchEngineProbe searchEngine,
        StatusService statusService, String contentIndex, AclTrackerView aclTracker, CycleTrigger cycleTrigger) {

    /**
     * Sources without cycle trigger.
     *
     * @param watermarkReader the watermark document
     * @param searchEngine the OpenSearch probe used to refresh the node index
     * @param statusService the status, for the lag reported on timeout
     * @param contentIndex the node index name
     * @param aclTracker the ACL tracker, {@link AclTrackerView#NONE} when there is none
     */
    public AwaitSources(WatermarkReader watermarkReader, SearchEngineProbe searchEngine, StatusService statusService,
            String contentIndex, AclTrackerView aclTracker) {
        this(watermarkReader, searchEngine, statusService, contentIndex, aclTracker, CycleTrigger.NONE);
    }

    /**
     * Sources without ACL tracker.
     *
     * @param watermarkReader the watermark document
     * @param searchEngine the OpenSearch probe used to refresh the node index
     * @param statusService the status, for the lag reported on timeout
     * @param contentIndex the node index name
     */
    public AwaitSources(WatermarkReader watermarkReader, SearchEngineProbe searchEngine, StatusService statusService,
            String contentIndex) {
        this(watermarkReader, searchEngine, statusService, contentIndex, AclTrackerView.NONE);
    }
}
