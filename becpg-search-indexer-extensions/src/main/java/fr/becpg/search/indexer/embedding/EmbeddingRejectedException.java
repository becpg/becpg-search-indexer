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
package fr.becpg.search.indexer.embedding;

/**
 * A batch refused for good: becpg-ai answered a client error, or vectors that do not match the mapping. Retrying the same
 * batch would fail again, so its entities are left without a new vector.
 */
public class EmbeddingRejectedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * @param message what was refused
     */
    public EmbeddingRejectedException(String message) {
        super(message);
    }
}
