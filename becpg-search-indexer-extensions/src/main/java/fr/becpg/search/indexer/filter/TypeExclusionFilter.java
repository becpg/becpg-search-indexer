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
package fr.becpg.search.indexer.filter;

import java.util.function.Supplier;

import org.springframework.batch.infrastructure.item.ItemProcessor;

import org.alfresco.database.connector.PrefixUriMapper;
import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.database.connector.model.QName;

/**
 * Drops the nodes whose type is excluded from the index, as the repository's {@code BecpgSearchTrackingComponent} did for Solr.
 * <p>
 * The node is dropped rather than turned into a delete: these types are data list items rewritten by every formulation, so a delete per cycle would bring back the writes this module removes, and a node never changes to an excluded type in practice. Documents written by an earlier run without the exclusion stay in the index until it is rebuilt. Deleted nodes (type {@code sys:deleted}) always go through.
 */
public class TypeExclusionFilter implements ItemProcessor<AlfrescoNode, AlfrescoNode> {

    private static final String PREFIX_SEPARATOR = ":";

    private final ExcludedTypes excludedTypes;
    private final Supplier<PrefixUriMapper> prefixes;

    /**
     * @param excludedTypes the excluded types
     * @param prefixes the current namespace prefix mapping (the upstream one can be replaced at startup)
     */
    public TypeExclusionFilter(ExcludedTypes excludedTypes, Supplier<PrefixUriMapper> prefixes) {
        this.excludedTypes = excludedTypes;
        this.prefixes = prefixes;
    }

    @Override
    public AlfrescoNode process(AlfrescoNode node) {
        QName type = node.getType();
        if (type == null || excludedTypes.isEmpty()) {
            return node;
        }
        String prefix = prefixes.get().getUriMapping(type.getUri());
        if (prefix == null) {
            return node;
        }
        return excludedTypes.contains(prefix + PREFIX_SEPARATOR + type.getLocalName()) ? null : node;
    }
}
