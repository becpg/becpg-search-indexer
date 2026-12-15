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

/**
 * Tells whether the search engine can hold the vectors, kept behind an interface so the worker is tested without a cluster.
 */
public interface KnnSupportProbe {

    /**
     * @return whether the k-NN plugin is installed on the cluster
     * @throws IOException if the cluster cannot be reached
     */
    boolean isKnnPluginInstalled() throws IOException;

    /**
     * @param index the index or alias name
     * @return whether every concrete index behind the name was created with {@code index.knn: true}
     * @throws IOException if the cluster cannot be reached
     */
    boolean isKnnIndex(String index) throws IOException;
}
