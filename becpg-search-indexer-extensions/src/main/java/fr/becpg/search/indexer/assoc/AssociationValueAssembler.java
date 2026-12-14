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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.alfresco.reindexing.config.PrefixNamespaceConfig;

/**
 * Turns association rows into the values of the association fields of each source node.
 * <p>
 * The field is named like a property, {@code prefix:localName} of the association type, with the prefix mapping the upstream indexer uses for properties ({@link PrefixNamespaceConfig}). An association whose namespace has no prefix is skipped, as is one whose name is in the upstream field exclusion list.
 */
public class AssociationValueAssembler {

    private static final Logger LOGGER = LoggerFactory.getLogger(AssociationValueAssembler.class);

    private static final String PREFIX_SEPARATOR = ":";

    private final PrefixNamespaceConfig prefixNamespaceConfig;
    private final AssociationValueFormat valueFormat;
    private final Set<String> excludedNames;
    private final Set<String> reportedUris = ConcurrentHashMap.newKeySet();

    /**
     * @param prefixNamespaceConfig the namespace prefix mapping shared with the upstream processors
     * @param valueFormat how a target node is written
     * @param excludedNames prefixed names never indexed (upstream {@code mediation.fields})
     */
    public AssociationValueAssembler(PrefixNamespaceConfig prefixNamespaceConfig, AssociationValueFormat valueFormat,
            Collection<String> excludedNames) {
        this.prefixNamespaceConfig = prefixNamespaceConfig;
        this.valueFormat = valueFormat;
        this.excludedNames = excludedNames == null ? Set.of() : new HashSet<>(excludedNames);
    }

    /**
     * Groups the associations by source node and by association type.
     *
     * @param associations the rows read from the database
     * @return for each source node id, the association fields ({@code prefix:localName}) and their target values in index order
     */
    public Map<Long, Map<String, List<String>>> assemble(List<NodeAssociation> associations) {
        Map<Long, Map<String, List<String>>> valuesByNode = new HashMap<>();
        Map<String, Optional<String>> namesByType = new HashMap<>();
        for (NodeAssociation association : associations) {
            String typeKey = association.namespaceUri() + PREFIX_SEPARATOR + association.localName();
            Optional<String> fieldName = namesByType.computeIfAbsent(typeKey, key -> fieldNameOf(association));
            fieldName.ifPresent(name -> addValue(valuesByNode, association, name));
        }
        return valuesByNode;
    }

    /**
     * Resolves the field name of an association type.
     *
     * @param association a row of that association type
     * @return {@code prefix:localName}, or empty when the namespace has no prefix or the name is excluded
     */
    Optional<String> fieldNameOf(NodeAssociation association) {
        String prefix = prefixNamespaceConfig.prefixUriMapper().getUriMapping(association.namespaceUri());
        if (prefix == null) {
            reportUnmappedNamespace(association);
            return Optional.empty();
        }
        String fieldName = String.join(PREFIX_SEPARATOR, prefix, association.localName());
        return excludedNames.contains(fieldName) ? Optional.empty() : Optional.of(fieldName);
    }

    private void addValue(Map<Long, Map<String, List<String>>> valuesByNode, NodeAssociation association, String fieldName) {
        String value = valueFormat.format(association.targetProtocol(), association.targetIdentifier(), association.targetUuid());
        valuesByNode.computeIfAbsent(association.sourceNodeId(), id -> new LinkedHashMap<>())
                .computeIfAbsent(fieldName, name -> new ArrayList<>())
                .add(value);
    }

    private void reportUnmappedNamespace(NodeAssociation association) {
        if (reportedUris.add(association.namespaceUri())) {
            LOGGER.warn("No prefix mapping for namespace {}; association {} and the others of this namespace are not indexed",
                    association.namespaceUri(), association.localName());
        }
    }
}
