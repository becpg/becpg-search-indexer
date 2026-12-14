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
