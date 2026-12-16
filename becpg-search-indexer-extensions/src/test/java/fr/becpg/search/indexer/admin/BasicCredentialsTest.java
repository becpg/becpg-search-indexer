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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class BasicCredentialsTest {

    @Test
    void parsesValidHeader() {
        Optional<BasicCredentials> credentials = BasicCredentials.parse("Basic " + encode("admin:pa:ss"));

        assertEquals(Optional.of(new BasicCredentials("admin", "pa:ss")), credentials);
    }

    @Test
    void acceptsLowerCaseScheme() {
        assertTrue(BasicCredentials.parse("basic " + encode("u:p")).isPresent());
    }

    @Test
    void rejectsMissingOrOtherScheme() {
        assertTrue(BasicCredentials.parse(null).isEmpty());
        assertTrue(BasicCredentials.parse("Bearer abc").isEmpty());
    }

    @Test
    void rejectsMalformedPayload() {
        assertTrue(BasicCredentials.parse("Basic !!!").isEmpty());
        assertTrue(BasicCredentials.parse("Basic " + encode("nocolon")).isEmpty());
        assertTrue(BasicCredentials.parse("Basic " + encode(":nouser")).isEmpty());
    }

    @Test
    void hidesPasswordInToString() {
        assertFalse(new BasicCredentials("u", "secret").toString().contains("secret"));
    }

    private static String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
