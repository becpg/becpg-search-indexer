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
 * Collaborators of {@link AclChangeTrackingService}, grouped to keep its constructor short.
 *
 * @param jobLauncher runs the reindex job on a window
 * @param watermarkStore persists the watermark
 * @param planner plans the next window
 * @param watermarkFactory derives the next watermark
 * @param runContext shares the run state with the step-scoped reader
 * @param failureCounter counts write failures
 */
public record AclTrackingCollaborators(AclReindexJobLauncher jobLauncher, AclWatermarkStore watermarkStore, AclWindowPlanner planner,
        AclWatermarkFactory watermarkFactory, AclTrackingRunContext runContext, AclWriteFailureCounter failureCounter) {
}
