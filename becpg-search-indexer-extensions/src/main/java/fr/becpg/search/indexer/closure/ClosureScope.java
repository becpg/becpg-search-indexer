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

import java.util.List;

/**
 * Which closure fields are computed for a set of entities.
 */
public enum ClosureScope {

    /** The where-used fields only, for the ancestors of a changed composition. */
    WHERE_USED,

    /** The collection and specification fields only, for the products of a changed collection or specification. */
    REFERENCES,

    /** Every closure field, for the entities written by the chunk. */
    ALL;

    /**
     * @return whether the where-used fields are computed
     */
    public boolean includesWhereUsed() {
        return this != REFERENCES;
    }

    /**
     * @return whether the collection and specification fields are computed
     */
    public boolean includesReferences() {
        return this != WHERE_USED;
    }

    /**
     * @return the fields written for this scope
     */
    public List<String> fields() {
        return switch (this) {
        case WHERE_USED -> ClosureFields.whereUsedFields();
        case REFERENCES -> ClosureFields.referenceFields();
        case ALL -> ClosureFields.allFields();
        };
    }
}
