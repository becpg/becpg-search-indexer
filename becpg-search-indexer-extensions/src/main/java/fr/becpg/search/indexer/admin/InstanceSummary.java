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
