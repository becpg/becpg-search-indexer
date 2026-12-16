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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SecretMatcherTest {

    @Test
    void matchesEqualValues() {
        assertTrue(SecretMatcher.matches("abc", "abc"));
    }

    @Test
    void rejectsDifferentValues() {
        assertFalse(SecretMatcher.matches("abc", "abd"));
        assertFalse(SecretMatcher.matches("abc", "abcd"));
    }

    @Test
    void blankExpectedNeverMatches() {
        assertFalse(SecretMatcher.matches("", ""));
        assertFalse(SecretMatcher.matches(null, "x"));
        assertFalse(SecretMatcher.matches("  ", "  "));
    }

    @Test
    void nullProvidedNeverMatches() {
        assertFalse(SecretMatcher.matches("abc", null));
    }
}
