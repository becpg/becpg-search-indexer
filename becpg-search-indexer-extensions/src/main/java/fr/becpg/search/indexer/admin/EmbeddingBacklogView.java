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

import java.util.OptionalLong;

import fr.becpg.search.indexer.embedding.EmbeddingWorker;

/**
 * What the status needs from the embedding worker: how many entity documents still wait for their vector.
 */
@FunctionalInterface
public interface EmbeddingBacklogView {

    /** View of an indexer without entity vectors: reports nothing. */
    EmbeddingBacklogView NONE = OptionalLong::empty;

    /**
     * @return the documents waiting for their vector, empty when the vectors are disabled
     */
    OptionalLong backlog();

    /**
     * @param worker the embedding worker, or {@code null} when the vectors are disabled
     * @return the view of that worker
     */
    static EmbeddingBacklogView of(EmbeddingWorker worker) {
        return worker == null ? NONE : worker::backlog;
    }
}
