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

import java.io.IOException;
import java.util.List;

/**
 * Computes the vectors of texts, kept behind an interface so the worker is tested without becpg-ai.
 */
@FunctionalInterface
public interface EmbeddingClient {

    /**
     * @param texts the texts, at most the batch size
     * @return their vectors, in the same order
     * @throws IOException if becpg-ai cannot be reached or fails transiently (the batch is retried)
     * @throws EmbeddingRejectedException if becpg-ai refuses the batch for good (the batch is not retried)
     */
    EmbeddingBatch embed(List<String> texts) throws IOException;
}
