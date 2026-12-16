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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The data list types nested on entity documents and the fields of their lines, read from the generated fields file.
 */
public final class DatalistModel {

    private final Map<String, DatalistType> types;

    private DatalistModel(Map<String, DatalistType> types) {
        this.types = types;
    }

    /**
     * @param types the list types, in file order
     * @return the model
     * @throws IllegalArgumentException if two list types share a local name, so they would share a nested field
     */
    public static DatalistModel of(List<DatalistType> types) {
        Map<String, DatalistType> byName = new LinkedHashMap<>();
        Set<String> fieldNames = new HashSet<>();
        for (DatalistType type : types) {
            if (!fieldNames.add(type.fieldName())) {
                throw new IllegalArgumentException("Two data list types map to the nested field " + type.fieldName());
            }
            byName.put(type.name(), type);
        }
        return new DatalistModel(byName);
    }

    /**
     * @return an empty model: no nested data list
     */
    public static DatalistModel empty() {
        return new DatalistModel(Map.of());
    }

    /**
     * @return the list types, in file order
     */
    public List<DatalistType> types() {
        return new ArrayList<>(types.values());
    }

    /**
     * @return whether no list type is nested
     */
    public boolean isEmpty() {
        return types.isEmpty();
    }

    /**
     * @param name the {@code prefix:localName} of a list item type
     * @return the list type, if nested
     */
    public Optional<DatalistType> type(String name) {
        return Optional.ofNullable(types.get(name));
    }

    /**
     * @return the {@code prefix:localName} of the list item types
     */
    public Set<String> typeNames() {
        return new LinkedHashSet<>(types.keySet());
    }

    /**
     * @param associations {@code true} for the peer associations, {@code false} for the properties
     * @return the {@code prefix:localName} of the fields of that origin, over all list types
     */
    public Set<String> fieldNames(boolean associations) {
        Set<String> names = new LinkedHashSet<>();
        for (DatalistType type : types.values()) {
            for (DatalistField field : type.fields()) {
                if (field.kind().isAssociation() == associations) {
                    names.add(field.name());
                }
            }
        }
        return names;
    }

    /**
     * @param typeName the {@code prefix:localName} of a list item type
     * @param fieldName the {@code prefix:localName} of a property or association
     * @return the field, when the list type has it
     */
    public Optional<DatalistField> field(String typeName, String fieldName) {
        DatalistType type = types.get(typeName);
        if (type == null) {
            return Optional.empty();
        }
        for (DatalistField field : type.fields()) {
            if (field.name().equals(fieldName)) {
                return Optional.of(field);
            }
        }
        return Optional.empty();
    }
}
