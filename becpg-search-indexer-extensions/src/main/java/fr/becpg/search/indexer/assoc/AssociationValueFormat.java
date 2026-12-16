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
package fr.becpg.search.indexer.assoc;

/**
 * How a target node is written in an association field.
 */
public enum AssociationValueFormat {

    /** The full node reference, {@code workspace://SpacesStore/<uuid>}, as AFTS queries name it. */
    NODEREF,

    /** The bare uuid, as the upstream indexer stores {@code d:noderef} property values. */
    UUID;

    private static final String STORE_SEPARATOR = "://";
    private static final String PATH_SEPARATOR = "/";

    /**
     * Formats a target node.
     *
     * @param protocol the store protocol of the target, e.g. {@code workspace}
     * @param identifier the store identifier of the target, e.g. {@code SpacesStore}
     * @param uuid the uuid of the target
     * @return the value written in the association field
     */
    public String format(String protocol, String identifier, String uuid) {
        if (this == UUID) {
            return uuid;
        }
        return String.join("", protocol, STORE_SEPARATOR, identifier, PATH_SEPARATOR, uuid);
    }
}
