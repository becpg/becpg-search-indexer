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
