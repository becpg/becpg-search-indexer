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
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Removes the association fields a node no longer has.
 * <p>
 * The upstream reindex upsert only assigns the fields carried by the event; it never removes the others. When the last target of an association type is removed, the event carries no field for it and the old values would stay searchable. The previous field set is read from the {@code PROPERTIES} field of the existing documents (one multi-get per chunk), and every association field this indexer mapped that is recorded there but no longer present is removed.
 */
public class StaleAssociationCleaner {

    private static final Logger LOGGER = LoggerFactory.getLogger(StaleAssociationCleaner.class);

    private final AssociationIndexGateway gateway;
    private final Supplier<String> indexNameSupplier;
    private final AssociationMappingRegistrar registrar;

    /**
     * @param gateway the search engine calls
     * @param indexNameSupplier the name of the index written by the current step
     * @param registrar the source of the association fields mapped by this indexer
     */
    public StaleAssociationCleaner(AssociationIndexGateway gateway, Supplier<String> indexNameSupplier,
            AssociationMappingRegistrar registrar) {
        this.gateway = gateway;
        this.indexNameSupplier = indexNameSupplier;
        this.registrar = registrar;
    }

    /**
     * Finds the association fields to remove, before the documents are overwritten.
     *
     * @param currentNamesByDocument the association names each document is about to receive, by document id
     * @return the encoded field names to remove, by document id; only documents with something to remove
     * @throws UncheckedIOException if the cluster cannot be reached
     */
    public Map<String, Set<String>> findStaleFields(Map<String, Set<String>> currentNamesByDocument) {
        if (currentNamesByDocument.isEmpty()) {
            return Map.of();
        }
        Set<String> registered = registrar.registeredAssociations();
        if (registered.isEmpty()) {
            return Map.of();
        }
        Map<String, Set<String>> previousNames = readPropertyNames(currentNamesByDocument);
        Map<String, Set<String>> staleFields = new HashMap<>();
        for (Map.Entry<String, Set<String>> previous : previousNames.entrySet()) {
            Set<String> current = currentNamesByDocument.getOrDefault(previous.getKey(), Set.of());
            Set<String> stale = staleFieldsOf(previous.getValue(), registered, current);
            if (!stale.isEmpty()) {
                staleFields.put(previous.getKey(), stale);
            }
        }
        return staleFields;
    }

    /**
     * Removes the stale fields found by {@link #findStaleFields(Map)}.
     *
     * @param staleFieldsByDocument the encoded field names to remove, by document id
     * @param runStartTime the start time of the writing run, in epoch milliseconds; documents written by a newer run keep their fields
     * @throws UncheckedIOException if the cluster cannot be reached or a removal failed, so the chunk is retried before it is written
     */
    public void removeStaleFields(Map<String, Set<String>> staleFieldsByDocument, long runStartTime) {
        if (staleFieldsByDocument.isEmpty()) {
            return;
        }
        String index = indexNameSupplier.get();
        try {
            gateway.removeFields(index, staleFieldsByDocument, runStartTime);
            if (LOGGER.isDebugEnabled()) {
                LOGGER.debug("Removed stale association fields from {} documents of index {}", staleFieldsByDocument.size(), index);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot remove stale association fields from index " + index, e);
        }
    }

    /**
     * @param previousNames the property names recorded on the document
     * @param registered the association names mapped by this indexer
     * @param current the association names the document is about to receive
     * @return the encoded names of the association fields to remove
     */
    static Set<String> staleFieldsOf(Set<String> previousNames, Set<String> registered, Set<String> current) {
        Set<String> stale = new HashSet<>();
        for (String name : previousNames) {
            if (registered.contains(name) && !current.contains(name)) {
                stale.add(AssociationMappingRegistrar.encode(name));
            }
        }
        return stale;
    }

    private Map<String, Set<String>> readPropertyNames(Map<String, Set<String>> currentNamesByDocument) {
        String index = indexNameSupplier.get();
        try {
            return gateway.readPropertyNames(index, currentNamesByDocument.keySet());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the previous property names from index " + index, e);
        }
    }
}
