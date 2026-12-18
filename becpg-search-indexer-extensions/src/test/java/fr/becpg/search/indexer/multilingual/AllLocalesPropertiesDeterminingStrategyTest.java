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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.alfresco.indexing.shared.multilingual.PropertiesPriorityBasedDeterminingStrategy;
import org.junit.jupiter.api.Test;

class AllLocalesPropertiesDeterminingStrategyTest {

    private static final String CHARACT_NAME = "bcpg:charactName";
    private static final String ERP_CODE = "bcpg:erpCode";

    private final AllLocalesPropertiesDeterminingStrategy strategy = new AllLocalesPropertiesDeterminingStrategy(
            new PropertiesPriorityBasedDeterminingStrategy(new String[] { "en" }));

    @Test
    void indexesEveryLocaleWithThePreferredOneFirst() {
        Map<String, Serializable> determined = strategy.determineProperties(Map.of(),
                Map.of(CHARACT_NAME, Map.of("fr", "Allemagne", "en", "Germany", "de", "Deutschland")));

        assertThat(determined).containsEntry(CHARACT_NAME, new ArrayList<>(List.of("Germany", "Deutschland", "Allemagne")));
    }

    @Test
    void keepsASingleStringWhenTheLocalesShareTheirValue() {
        Map<String, Serializable> determined = strategy.determineProperties(Map.of(),
                Map.of(CHARACT_NAME, Map.of("fr", "Sel", "en", "Sel")));

        assertThat(determined).containsEntry(CHARACT_NAME, "Sel");
    }

    @Test
    void ignoresTheBlankLocales() {
        Map<String, Serializable> determined = strategy.determineProperties(Map.of(),
                Map.of(CHARACT_NAME, Map.of("fr", "Allemagne", "en", " ")));

        assertThat(determined).containsEntry(CHARACT_NAME, "Allemagne");
    }

    @Test
    void leavesThePlainPropertiesUntouched() {
        Map<String, Serializable> properties = new HashMap<>();
        properties.put(ERP_CODE, "DE");

        Map<String, Serializable> determined = strategy.determineProperties(properties,
                Map.of(CHARACT_NAME, Map.of("fr", "Allemagne", "en", "Germany")));

        assertThat(determined).containsEntry(ERP_CODE, "DE");
    }

    @Test
    void returnsThePropertiesWithoutLocalizedValues() {
        Map<String, Serializable> determined = strategy.determineProperties(Map.of(ERP_CODE, "DE"), null);

        assertThat(determined).containsExactlyEntriesOf(Map.of(ERP_CODE, "DE"));
    }
}
