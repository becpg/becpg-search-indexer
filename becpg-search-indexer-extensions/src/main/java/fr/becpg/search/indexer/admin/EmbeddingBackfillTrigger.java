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

import fr.becpg.search.indexer.embedding.EmbeddingBackfill;

/**
 * Starts the embedding backfill from the admin actions.
 */
@FunctionalInterface
public interface EmbeddingBackfillTrigger {

    /** Trigger of an indexer without entity vectors: the action is not available. */
    EmbeddingBackfillTrigger NONE = () -> {
        throw new UnsupportedActionException("Entity vectors are disabled (becpg.embedding.enabled=false)");
    };

    /**
     * @return whether a run was started, false when one is already running
     * @throws UnsupportedActionException when the entity vectors are disabled
     */
    boolean start();

    /**
     * @param backfill the backfill, or {@code null} when the vectors are disabled
     * @return the trigger of that backfill
     */
    static EmbeddingBackfillTrigger of(EmbeddingBackfill backfill) {
        return backfill == null ? NONE : backfill::start;
    }
}
