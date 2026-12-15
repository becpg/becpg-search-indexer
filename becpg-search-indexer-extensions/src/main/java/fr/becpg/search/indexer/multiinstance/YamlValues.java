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
package fr.becpg.search.indexer.multiinstance;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Typed reads of the maps SnakeYAML returns for the instance registry. A missing key reads as empty; a key of the wrong shape is an {@link InvalidRegistryException}.
 */
final class YamlValues {

    private static final String NOT_A_MAP = "' must be a map";
    private static final String NOT_A_LIST = "' must be a list";
    private static final String NOT_A_SCALAR = "' must be a single value";
    private static final String NOT_A_BOOLEAN = "' must be true or false";
    private static final String QUOTE = "'";

    private YamlValues() {
    }

    /**
     * @param document the loaded YAML document
     * @return the document as a map, empty for an empty file
     */
    static Map<String, Object> root(Object document) {
        if (document == null) {
            return Map.of();
        }
        return asMap("registry", document);
    }

    /**
     * @param parent a map
     * @param key the key
     * @return the nested map, empty when the key is absent
     */
    static Map<String, Object> map(Map<String, Object> parent, String key) {
        Object value = parent.get(key);
        return value == null ? Map.of() : asMap(key, value);
    }

    /**
     * @param parent a map
     * @param key the key
     * @return the nested list, empty when the key is absent
     */
    static List<?> list(Map<String, Object> parent, String key) {
        Object value = parent.get(key);
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?> list) {
            return list;
        }
        throw new InvalidRegistryException(QUOTE + key + NOT_A_LIST);
    }

    /**
     * @param parent a map
     * @param key the key
     * @return the trimmed scalar as text, or {@code null} when absent or blank
     */
    static String string(Map<String, Object> parent, String key) {
        Object value = parent.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Map<?, ?> || value instanceof List<?>) {
            throw new InvalidRegistryException(QUOTE + key + NOT_A_SCALAR);
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * @param parent a map
     * @param key the key
     * @param defaultValue the value when the key is absent
     * @return the boolean
     */
    static boolean bool(Map<String, Object> parent, String key, boolean defaultValue) {
        Object value = parent.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Boolean flag) {
            return flag;
        }
        throw new InvalidRegistryException(QUOTE + key + NOT_A_BOOLEAN);
    }

    /**
     * @param parent a map
     * @param key the key
     * @return the nested map with every value as text, in file order, empty when absent
     */
    static Map<String, String> stringMap(Map<String, Object> parent, String key) {
        Map<String, String> values = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : map(parent, key).entrySet()) {
            if (entry.getValue() instanceof Map<?, ?> || entry.getValue() instanceof List<?>) {
                throw new InvalidRegistryException(QUOTE + key + "." + entry.getKey() + NOT_A_SCALAR);
            }
            values.put(entry.getKey(), entry.getValue() == null ? "" : String.valueOf(entry.getValue()));
        }
        return values;
    }

    /**
     * @param name the key, for the message
     * @param value a YAML node
     * @return the node as a map with text keys
     */
    static Map<String, Object> asMap(String name, Object value) {
        if (!(value instanceof Map<?, ?> raw)) {
            throw new InvalidRegistryException(QUOTE + name + NOT_A_MAP);
        }
        Map<String, Object> map = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            map.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return map;
    }
}
