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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class ExcludedTypesTest {

    private static final String PRODUCT_LIST_ITEM = "bcpg:productListItem";
    private static final String COMPO_LIST = "bcpg:compoList";
    private static final String TASK_LIST = "pjt:taskList";

    @Test
    void combinesTheConfiguredAndTheGeneratedTypes() {
        ExcludedTypes types = ExcludedTypes.of(List.of(PRODUCT_LIST_ITEM), List.of(COMPO_LIST), List.of());

        assertTrue(types.contains(PRODUCT_LIST_ITEM));
        assertTrue(types.contains(COMPO_LIST));
        assertEquals(2, types.size());
    }

    @Test
    void removesTheIncludedTypes() {
        ExcludedTypes types = ExcludedTypes.of(List.of(PRODUCT_LIST_ITEM), List.of(TASK_LIST), List.of(TASK_LIST));

        assertFalse(types.contains(TASK_LIST));
        assertTrue(types.contains(PRODUCT_LIST_ITEM));
    }

    @Test
    void ignoresBlankAndMissingValues() {
        ExcludedTypes types = ExcludedTypes.of(Arrays.asList(" " + COMPO_LIST + " ", "", null), null, null);

        assertTrue(types.contains(COMPO_LIST));
        assertEquals(1, types.size());
    }

    @Test
    void isEmptyWithoutAnyType() {
        assertTrue(ExcludedTypes.of(List.of(), List.of(), List.of(TASK_LIST)).isEmpty());
    }
}
