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
/**
 * Entity vectors for the hybrid search (L7), off by default ({@code becpg.embedding.enabled}).
 * <p>
 * The step writer queues the entity documents it wrote; a worker of its own builds their consolidated text from the
 * indexed document, asks becpg-ai ({@code POST /internal/ai/embed}) for the vectors of the texts that changed, and writes
 * {@code emb}, {@code emb_model} and {@code emb_hash} with {@code doc} partial updates. See {@code becpg/docs/vectors.md}.
 */
package fr.becpg.search.indexer.embedding;
