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

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

/**
 * User name and password decoded from an HTTP Basic {@code Authorization} header.
 *
 * @param user the user name
 * @param password the password
 */
public record BasicCredentials(String user, String password) {

    private static final String BASIC_PREFIX = "Basic ";
    private static final char SEPARATOR = ':';

    /**
     * Decodes an {@code Authorization} header value.
     *
     * @param header the raw header value, possibly {@code null}
     * @return the credentials, or empty when the header is missing, not Basic or malformed
     */
    public static Optional<BasicCredentials> parse(String header) {
        if (header == null || !header.regionMatches(true, 0, BASIC_PREFIX, 0, BASIC_PREFIX.length())) {
            return Optional.empty();
        }
        return decode(header.substring(BASIC_PREFIX.length()).trim());
    }

    private static Optional<BasicCredentials> decode(String encoded) {
        try {
            String decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
            int separator = decoded.indexOf(SEPARATOR);
            if (separator <= 0) {
                return Optional.empty();
            }
            return Optional.of(new BasicCredentials(decoded.substring(0, separator), decoded.substring(separator + 1)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * Hides the password from logs and debuggers.
     *
     * @return the user name only
     */
    @Override
    public String toString() {
        return "BasicCredentials[user=" + user + "]";
    }
}
