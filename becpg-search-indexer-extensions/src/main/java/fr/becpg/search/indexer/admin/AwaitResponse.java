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
