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

import java.util.Map;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;

/**
 * Prepares a child context before its refresh: puts the instance overlay first in its environment and registers the singletons shared with the parent, so that the upstream {@code @ConditionalOnMissingBean} back off and reuse them.
 */
final class InstanceContextInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    /** Prefix of the name of the overlay property source. */
    static final String PROPERTY_SOURCE_PREFIX = "becpg-instance-";

    private final InstanceDefinition definition;
    private final Map<String, Object> sharedSingletons;

    /**
     * @param definition the registry entry
     * @param sharedSingletons the parent beans to reuse, by bean name
     */
    InstanceContextInitializer(InstanceDefinition definition, Map<String, Object> sharedSingletons) {
        this.definition = definition;
        this.sharedSingletons = Map.copyOf(sharedSingletons);
    }

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        MapPropertySource overlay = new MapPropertySource(PROPERTY_SOURCE_PREFIX + definition.id(),
                InstancePropertyOverlay.of(definition));
        context.getEnvironment().getPropertySources().addFirst(overlay);
        sharedSingletons.forEach(context.getBeanFactory()::registerSingleton);
    }
}
