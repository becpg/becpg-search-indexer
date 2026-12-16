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
import java.util.Collection;
import java.util.List;
import java.util.Map;

import jakarta.json.JsonObject;

/**
 * Search engine reads of the enriched text and of the backfill.
 */
public interface LabelSourceGateway {

    /**
     * @param index the index or alias name
     * @param documentIds the document ids (node uuids)
     * @param includes the top-level fields to read
     * @return the filtered source of each document found
     * @throws IOException if the cluster cannot be reached or the read failed for a document
     */
    Map<String, JsonObject> readSources(String index, Collection<String> documentIds, Collection<String> includes) throws IOException;

    /**
     * Pages through the ids of the documents of some types.
     *
     * @param index the index or alias name
     * @param types the prefixed type names ({@code TYPE} field)
     * @param pageSize the ids per page
     * @param consumer receives each page
     * @throws IOException if the cluster cannot be reached
     * @throws InterruptedException if the consumer was interrupted
     */
    void scanIds(String index, Collection<String> types, int pageSize, PageConsumer consumer) throws IOException, InterruptedException;

    /**
     * Receives a page of ids.
     */
    @FunctionalInterface
    interface PageConsumer {

        /**
         * @param ids the ids of the page
         * @throws InterruptedException if the consumer was interrupted while waiting
         */
        void accept(List<String> ids) throws InterruptedException;
    }
}
