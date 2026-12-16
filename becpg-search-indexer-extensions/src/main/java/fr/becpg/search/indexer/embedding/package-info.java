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
/**
 * Entity vectors for the hybrid search (L7), off by default ({@code becpg.embedding.enabled}).
 * <p>
 * The step writer queues the entity documents it wrote; a worker of its own builds their consolidated text from the
 * indexed document, asks becpg-ai ({@code POST /internal/ai/embed}) for the vectors of the texts that changed, and writes
 * {@code emb}, {@code emb_model} and {@code emb_hash} with {@code doc} partial updates. See {@code becpg/docs/vectors.md}.
 */
package fr.becpg.search.indexer.embedding;
