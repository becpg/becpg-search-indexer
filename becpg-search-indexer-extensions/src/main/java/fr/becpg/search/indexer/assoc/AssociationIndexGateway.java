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
package fr.becpg.search.indexer.assoc;

import java.io.IOException;
import java.util.Collection;
import java.util.Map;
import java.util.Set;

/**
 * The few search engine calls the association indexing needs, kept behind an interface so the registration and clean-up rules are tested without a cluster.
 */
public interface AssociationIndexGateway {

    /** Meta key holding the {@code prefix:localName} of a field, as the repository writes it. */
    String META_DECODED_NAME = "DecodedQualifiedName";

    /** Meta key marking the fields this indexer maps for associations (at most 20 characters). */
    String META_FIELD_KIND = "BecpgFieldKind";

    /** Value of {@link #META_FIELD_KIND} for an association field. */
    String FIELD_KIND_ASSOCIATION = "association";

    /**
     * Reads the current mapping of the index.
     *
     * @param index the index or alias name
     * @return the top-level field names, the association fields already mapped and the field count
     * @throws IOException if the cluster cannot be reached
     */
    IndexMappingSnapshot readMapping(String index) throws IOException;

    /**
     * Reads {@code index.mapping.total_fields.limit}.
     *
     * @param index the index or alias name
     * @return the limit, or 0 when the settings do not say
     * @throws IOException if the cluster cannot be reached
     */
    long readTotalFieldsLimit(String index) throws IOException;

    /**
     * Maps one association field as a keyword carrying its decoded name in {@code meta}.
     *
     * @param index the index or alias name
     * @param prefixedName the {@code prefix:localName} of the association type
     * @throws IOException if the cluster cannot be reached or fails transiently (timeout, overload), so the chunk is retried
     * @throws AssociationMappingRejectedException if the cluster refuses the mapping for good (invalid field, field limit)
     */
    void putAssociationField(String index, String prefixedName) throws IOException;

    /**
     * Reads the property names recorded on existing documents.
     *
     * @param index the index or alias name
     * @param documentIds the document ids (node references)
     * @return the recorded {@code prefix:localName} names by document id, for the documents found
     * @throws IOException if the cluster cannot be reached or the read failed for one of the documents
     */
    Map<String, Set<String>> readPropertyNames(String index, Collection<String> documentIds) throws IOException;

    /**
     * Identifies the concrete indices behind a name, so a deleted and recreated index is told apart from the one whose mapping was cached.
     *
     * @param index the index or alias name
     * @return the concrete index names and their UUIDs, in a stable order
     * @throws IOException if the cluster cannot be reached
     */
    String readIndexIdentity(String index) throws IOException;

    /**
     * Removes fields from existing documents, except from the documents written after the given time.
     *
     * @param index the index or alias name
     * @param encodedFieldsByDocument the encoded field names to remove, by document id
     * @param notModifiedAfter the start time of the writing run, in epoch milliseconds: a document whose {@code METADATA_INDEXING_LAST_UPDATE} is later was written by a newer run and is left as it is
     * @throws IOException if the cluster cannot be reached or the removal failed for an existing document
     */
    void removeFields(String index, Map<String, Set<String>> encodedFieldsByDocument, long notModifiedAfter) throws IOException;
}
