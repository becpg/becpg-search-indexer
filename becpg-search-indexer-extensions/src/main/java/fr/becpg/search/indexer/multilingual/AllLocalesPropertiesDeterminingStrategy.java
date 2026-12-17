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
package fr.becpg.search.indexer.multilingual;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.alfresco.indexing.shared.PropertiesDeterminingStrategy;

/**
 * Indexes every locale of a multilingual property, so that a search finds a characteristic by its name in any
 * language ("Allemagne" as well as "Germany").
 * <p>
 * Upstream keeps a single locale, the first one of {@code elasticsearch.localizedProperties.priority}. The value of
 * that locale stays first, which keeps the sort and the display of a single-locale node unchanged; the values of the
 * other locales follow in locale order, without duplicates. A property with one distinct value stays a plain string,
 * the non-blank one when upstream fell back on a blank locale.
 * The properties that are not multilingual are left as the delegate determined them.
 */
public class AllLocalesPropertiesDeterminingStrategy implements PropertiesDeterminingStrategy {

    private final PropertiesDeterminingStrategy priorityStrategy;

    /**
     * @param priorityStrategy the upstream strategy, which picks the value of the preferred locale
     */
    public AllLocalesPropertiesDeterminingStrategy(PropertiesDeterminingStrategy priorityStrategy) {
        this.priorityStrategy = priorityStrategy;
    }

    @Override
    public Map<String, Serializable> determineProperties(Map<String, Serializable> properties,
            Map<String, Map<String, String>> localizedProperties) {
        Map<String, Serializable> determined = priorityStrategy.determineProperties(properties, localizedProperties);
        if (localizedProperties != null) {
            localizedProperties.forEach((name, valuesByLocale) -> addOtherLocales(determined, name, valuesByLocale));
        }
        return determined;
    }

    private static void addOtherLocales(Map<String, Serializable> determined, String name, Map<String, String> valuesByLocale) {
        if (valuesByLocale == null) {
            return;
        }
        Set<String> values = new LinkedHashSet<>();
        if (determined.get(name) instanceof String preferred) {
            addText(values, preferred);
        }
        new TreeMap<>(valuesByLocale).values().forEach(value -> addText(values, value));
        if (values.size() > 1) {
            determined.put(name, new ArrayList<>(values));
        } else if (values.size() == 1) {
            determined.put(name, values.iterator().next());
        }
    }

    private static void addText(Set<String> values, String value) {
        if ((value != null) && !value.isBlank()) {
            values.add(value);
        }
    }
}
