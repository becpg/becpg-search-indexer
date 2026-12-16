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
package fr.becpg.search.indexer.multiinstance;

/**
 * Signals an instance registry, or one of its entries, that cannot be used. The message names the entry and the reason, never a secret.
 */
public class InvalidRegistryException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * @param message what is wrong, without any secret
     */
    public InvalidRegistryException(String message) {
        super(message);
    }

    /**
     * @param message what is wrong, without any secret
     * @param cause the parsing failure
     */
    public InvalidRegistryException(String message, Throwable cause) {
        super(message, cause);
    }
}
