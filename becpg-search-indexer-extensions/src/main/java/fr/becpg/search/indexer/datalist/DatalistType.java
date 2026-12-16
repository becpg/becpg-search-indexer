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
package fr.becpg.search.indexer.datalist;

import java.util.List;

/**
 * A data list item type nested on its entity document, with the fields of its lines.
 *
 * @param name the {@code prefix:localName} of the list item type
 * @param fields the fields of a line
 */
public record DatalistType(String name, List<DatalistField> fields) {

    /** Prefix of the nested field of a list on the entity document. */
    public static final String FIELD_PREFIX = "dl_";

    /** Keyword field of every nested element holding the node reference of its line, {@code workspace://SpacesStore/<uuid>}. */
    public static final String LINE_ID_FIELD = "LINE_ID";

    /** Sub-field path separator of a nested field. */
    private static final String PATH_SEPARATOR = ".";

    private static final String PREFIX_SEPARATOR = ":";

    /**
     * @param name the {@code prefix:localName} of the list item type
     * @param fields the fields of a line
     */
    public DatalistType {
        fields = List.copyOf(fields);
    }

    /**
     * @return the nested field of the entity document, {@code dl_<localName>}
     */
    public String fieldName() {
        return FIELD_PREFIX + name.substring(name.indexOf(PREFIX_SEPARATOR) + 1);
    }

    /**
     * @return the full path of the line reference inside the nested field, {@code dl_<localName>.LINE_ID}
     */
    public String lineIdPath() {
        return fieldName() + PATH_SEPARATOR + LINE_ID_FIELD;
    }
}
