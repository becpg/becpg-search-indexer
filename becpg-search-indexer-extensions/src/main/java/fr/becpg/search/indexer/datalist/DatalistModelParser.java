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
package fr.becpg.search.indexer.datalist;

import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import fr.becpg.search.indexer.filter.ExcludedTypesFileReader;

/**
 * Reads the generated data list fields file: one {@code <list item type> <field> <kind>} per line, blank lines and {@code #} comments ignored.
 */
public class DatalistModelParser {

    private static final String SEPARATOR = "\\s+";
    private static final int COLUMNS = 3;
    private static final int COLUMN_TYPE = 0;
    private static final int COLUMN_FIELD = 1;
    private static final int COLUMN_KIND = 2;

    private final ExcludedTypesFileReader lineReader = new ExcludedTypesFileReader();

    /**
     * Reads a fields file.
     *
     * @param location a Spring resource location or a plain file path; blank for none
     * @return the model, empty when no location is set
     * @throws IllegalStateException when the file cannot be read, so a wrong location stops the indexer
     * @throws IllegalArgumentException when a line is malformed
     */
    public DatalistModel read(String location) {
        try {
            return parse(lineReader.read(location));
        } catch (UncheckedIOException e) {
            throw new IllegalStateException("Cannot read the data list fields file " + location, e);
        }
    }

    /**
     * @param lines the meaningful lines of the file
     * @return the model, list types in order of first appearance
     * @throws IllegalArgumentException when a line does not have three columns or names an unknown kind
     */
    public DatalistModel parse(List<String> lines) {
        Map<String, List<DatalistField>> fieldsByType = new LinkedHashMap<>();
        for (String line : lines) {
            String[] columns = line.trim().split(SEPARATOR);
            if (columns.length != COLUMNS) {
                throw new IllegalArgumentException("Data list field line must read '<type> <field> <kind>': " + line);
            }
            DatalistFieldKind kind = DatalistFieldKind.fromToken(columns[COLUMN_KIND])
                    .orElseThrow(() -> new IllegalArgumentException("Unknown data list field kind in: " + line));
            fieldsByType.computeIfAbsent(columns[COLUMN_TYPE], type -> new ArrayList<>())
                    .add(new DatalistField(columns[COLUMN_FIELD], kind));
        }
        List<DatalistType> types = new ArrayList<>();
        fieldsByType.forEach((type, fields) -> types.add(new DatalistType(type, fields)));
        return DatalistModel.of(types);
    }
}
