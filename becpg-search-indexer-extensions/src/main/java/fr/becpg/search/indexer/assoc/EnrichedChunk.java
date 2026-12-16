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
package fr.becpg.search.indexer.assoc;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.alfresco.reindexing.model.ReindexingEvent;

/**
 * A chunk of events carrying their association fields, and the association fields to remove from existing documents.
 *
 * @param events the events in their original order, enriched when they have associations
 * @param staleFields the encoded association field names to remove, by document id
 */
public record EnrichedChunk(List<ReindexingEvent> events, Map<String, Set<String>> staleFields) {
}
