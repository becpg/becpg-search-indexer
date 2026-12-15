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
 * One entry of {@code GET /becpg/api/v1/instances}; carries no secret.
 *
 * @param id the instance id
 * @param state the life cycle state of the instance ({@code RUNNING}, {@code STARTING}, {@code FAILED_TO_START}, {@code STOPPING})
 * @param contentIndex the node index
 * @param repositoryUrl the repository base URL, or {@code null} when unknown
 * @param lastError why the last start failed (exception class only), or {@code null}
 * @param failedStarts the start failures in a row
 * @param nextRetryAt when the next start is attempted (ISO-8601), or {@code null}
 */
public record InstanceSummary(String id, String state, String contentIndex, String repositoryUrl, String lastError,
        int failedStarts, String nextRetryAt) {

    /** State of an instance whose indexing runs. */
    public static final String RUNNING = "RUNNING";
}
