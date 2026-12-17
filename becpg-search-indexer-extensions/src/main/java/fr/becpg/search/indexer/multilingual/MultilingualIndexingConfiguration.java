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

import org.alfresco.indexing.shared.PropertiesDeterminingStrategy;
import org.alfresco.indexing.shared.multilingual.PropertiesPriorityBasedDeterminingStrategy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Makes the indexer index every locale of the multilingual properties; on by default, switched off with
 * {@code becpg.localized-properties.all-locales=false} (a single locale is then indexed, as upstream).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "becpg.localized-properties.all-locales", havingValue = "true", matchIfMissing = true)
public class MultilingualIndexingConfiguration {

    /**
     * @param localePriorityList the preferred locales, whose value comes first
     * @return the strategy used in place of the upstream one
     */
    @Bean
    @Primary
    public PropertiesDeterminingStrategy becpgPropertiesDeterminingStrategy(
            @Value("${elasticsearch.localizedProperties.priority:en}") String[] localePriorityList) {
        return new AllLocalesPropertiesDeterminingStrategy(new PropertiesPriorityBasedDeterminingStrategy(localePriorityList));
    }
}
