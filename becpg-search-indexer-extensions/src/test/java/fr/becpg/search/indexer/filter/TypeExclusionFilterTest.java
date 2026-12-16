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
package fr.becpg.search.indexer.filter;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.alfresco.database.connector.PrefixUriMapper;
import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.database.connector.model.QName;

class TypeExclusionFilterTest {

    private static final String BECPG_URI = "http://www.bcpg.fr/model/becpg/1.0";
    private static final String UNKNOWN_URI = "http://example.org/model/unknown/1.0";
    private static final Map<String, String> PREFIXES = Map.of(BECPG_URI, "bcpg");
    private static final PrefixUriMapper MAPPER = PREFIXES::get;

    private final TypeExclusionFilter filter = new TypeExclusionFilter(
            ExcludedTypes.of(List.of("bcpg:compoList"), List.of(), List.of()), () -> MAPPER);

    @Test
    void dropsANodeOfAnExcludedType() {
        assertNull(filter.process(node(QName.newTransientInstance(BECPG_URI, "compoList"))));
    }

    @Test
    void keepsANodeOfAnotherType() {
        AlfrescoNode node = node(QName.newTransientInstance(BECPG_URI, "finishedProduct"));

        assertSame(node, filter.process(node));
    }

    @Test
    void keepsADelete() {
        AlfrescoNode node = node(QName.NODE_DELETED_MARKER);

        assertSame(node, filter.process(node));
    }

    @Test
    void leavesAnUnmappedNamespaceToTheUpstreamProcessors() {
        AlfrescoNode node = node(QName.newTransientInstance(UNKNOWN_URI, "compoList"));

        assertSame(node, filter.process(node));
    }

    @Test
    void keepsANodeWithoutType() {
        AlfrescoNode node = node(null);

        assertSame(node, filter.process(node));
    }

    private static AlfrescoNode node(QName type) {
        AlfrescoNode node = new AlfrescoNode();
        node.setId(1L);
        node.setType(type);
        return node;
    }
}
