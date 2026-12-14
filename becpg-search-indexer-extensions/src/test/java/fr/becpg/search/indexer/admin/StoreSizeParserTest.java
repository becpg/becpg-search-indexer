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
package fr.becpg.search.indexer.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

class StoreSizeParserTest {

    @Test
    void sumsNumericValues() {
        assertEquals(OptionalLong.of(300L), StoreSizeParser.sum(List.of("100", " 200 ")));
    }

    @Test
    void ignoresBlankAndInvalidValues() {
        assertEquals(OptionalLong.of(5L), StoreSizeParser.sum(Arrays.asList("5", null, "", "12kb")));
    }

    @Test
    void emptyWhenNothingReadable() {
        assertEquals(OptionalLong.empty(), StoreSizeParser.sum(Arrays.asList(null, "")));
        assertEquals(OptionalLong.empty(), StoreSizeParser.sum(List.of()));
    }
}
