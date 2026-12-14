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
 * Body of {@code GET /becpg/api/v1/await}.
 *
 * @param indexed whether the watermark passed the commit time
 * @param commitTime the requested commit time
 * @param watermarkEpochMs the last watermark read, or {@code null}
 * @param refreshed whether the node index was refreshed (only when indexed)
 * @param waitedMs how long the request waited
 * @param lagSeconds the last known lag of the indexer (on timeout), or {@code null}
 * @param message a human readable outcome
 */
public record AwaitResponse(boolean indexed, long commitTime, Long watermarkEpochMs, Boolean refreshed, long waitedMs,
        Long lagSeconds, String message) {
}
