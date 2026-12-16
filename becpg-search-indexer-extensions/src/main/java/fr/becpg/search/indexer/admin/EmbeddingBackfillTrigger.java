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
