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
package fr.becpg.search.indexer.closure;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.opensearch.client.opensearch._types.mapping.Property;

/**
 * The search engine calls that write the beCPG fields of entity documents, kept behind an interface so the enrichment rules are tested without a cluster.
 */
public interface EntityDocumentGateway {

    /**
     * Adds fields to the index mapping; mapping an existing field again with the same definition changes nothing.
     *
     * @param index the index or alias name
     * @param properties the top-level fields, by name
     * @throws IOException if the cluster cannot be reached or fails transiently
     * @throws EntityMappingRejectedException if the cluster refuses the mapping for good (conflict, field limit)
     */
    void putMapping(String index, Map<String, Property> properties) throws IOException;

    /**
     * Raises {@code index.mapping.nested_fields.limit} (a dynamic setting, 50 by default) when it is below the number of
     * nested fields about to be mapped plus a headroom; never lowers it.
     *
     * @param index the index or alias name
     * @param nestedFields the number of nested fields the mapping will hold
     * @throws IOException if the cluster cannot be reached
     */
    default void ensureNestedFieldsLimit(String index, int nestedFields) throws IOException {
        // most gateways (tests) have no limit to raise
    }

    /**
     * Reads keyword fields of existing documents.
     *
     * @param index the index or alias name
     * @param documentIds the document ids (node uuids)
     * @param fields the fields to read
     * @return for each document found, its values of the fields present in its source
     * @throws IOException if the cluster cannot be reached or the read failed for a document
     */
    Map<String, Map<String, List<String>>> readKeywordFields(String index, Collection<String> documentIds, Collection<String> fields)
            throws IOException;

    /**
     * Finds the documents holding one of the values in one of the fields.
     *
     * @param index the index or alias name
     * @param fields the keyword fields searched
     * @param values the values looked for
     * @param limit the maximum number of documents returned
     * @return the ids of the documents found
     * @throws IOException if the cluster cannot be reached
     */
    List<String> findReferencing(String index, Collection<String> fields, Collection<String> values, int limit) throws IOException;

    /**
     * Finds the documents holding one of the values in a sub-field of one of their nested elements, with one search.
     *
     * @param index the index or alias name
     * @param fieldPaths the full paths of the nested keyword sub-fields searched, {@code <nested path>.<sub-field>}
     * @param values the values looked for
     * @param limit the maximum number of documents returned
     * @return the ids of the documents found
     * @throws IOException if the cluster cannot be reached
     */
    List<String> findByNestedValues(String index, Collection<String> fieldPaths, Collection<String> values, int limit)
            throws IOException;

    /**
     * Merges fields into existing documents ({@code doc} partial update, no script); a missing document is skipped.
     *
     * @param index the index or alias name
     * @param documents the fields to write, by document id
     * @throws IOException if the cluster cannot be reached or the update failed for an existing document
     */
    void partialUpdate(String index, Map<String, Map<String, Object>> documents) throws IOException;
}
