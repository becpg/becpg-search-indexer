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
package fr.becpg.search.indexer.closure;

import java.util.Optional;

/**
 * A where-used relation: the association of a data list line that links an entity to one of its components, followed level by level as {@code WUsedListService} does.
 */
public enum ClosureKind {

    /** Composition: {@code bcpg:compoList} lines, through {@code bcpg:compoListProduct}. */
    COMPO("bcpg:compoListProduct", "becpg_wused_compo"),

    /** Packaging: {@code bcpg:packagingList} lines, through {@code bcpg:packagingListProduct} (packaging kits are followed). */
    PACKAGING("bcpg:packagingListProduct", "becpg_wused_packaging"),

    /** Process resources: {@code mpm:processList} lines, through {@code mpm:plResource}. */
    RESOURCE("mpm:plResource", "becpg_wused_resource");

    private final String association;
    private final String fieldName;

    ClosureKind(String association, String fieldName) {
        this.association = association;
        this.fieldName = fieldName;
    }

    /**
     * @return the {@code prefix:localName} of the line association followed
     */
    public String association() {
        return association;
    }

    /**
     * @return the keyword field of the entity document holding every node reached below the entity
     */
    public String fieldName() {
        return fieldName;
    }

    /**
     * @param prefixedName a {@code prefix:localName}
     * @return the kind following that association, if any
     */
    public static Optional<ClosureKind> ofAssociation(String prefixedName) {
        for (ClosureKind kind : values()) {
            if (kind.association.equals(prefixedName)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}
