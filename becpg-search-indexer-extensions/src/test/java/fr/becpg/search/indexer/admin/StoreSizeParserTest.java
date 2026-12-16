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
