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
package fr.becpg.search.indexer.namespace;

/**
 * One entry of the {@code /api/solr/modelsdiff} answer of the repository.
 *
 * @param name the model QName ({@code {uri}localName})
 * @param type {@code NEW}, {@code CHANGED}, {@code REMOVED} or {@code UNCHANGED}
 * @param newChecksum the checksum of the current model, {@code null} when removed
 */
public record ModelDiff(String name, String type, Long newChecksum) {

    private static final String REMOVED = "REMOVED";
    private static final String UNCHANGED = "UNCHANGED";

    /**
     * @return whether the model must be read again
     */
    public boolean needsFetch() {
        return !REMOVED.equals(type) && !UNCHANGED.equals(type);
    }

    /**
     * @return whether the model no longer exists
     */
    public boolean isRemoved() {
        return REMOVED.equals(type);
    }
}
