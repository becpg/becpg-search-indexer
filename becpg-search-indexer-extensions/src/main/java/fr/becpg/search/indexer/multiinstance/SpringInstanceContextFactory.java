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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.logging.LoggingApplicationListener;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Starts the child of an instance as a separate Spring Boot application (design option A): the upstream {@code BatchIndexingApp} graph with the beCPG extensions, without web server, configured by the {@link InstancePropertyOverlay}.
 * <p>
 * The child has no parent context: autowiring by type would otherwise see the parent beans. The only shared objects are the singletons registered by the {@link InstanceContextInitializer} (the OpenSearch client). The {@link LoggingApplicationListener} is removed from the child, which would otherwise reinitialise the logging system of the whole process at each start.
 */
public class SpringInstanceContextFactory implements InstanceContextFactory {

    private final Class<?> childApplicationClass;
    private final Map<String, Object> sharedSingletons;

    /**
     * @param childApplicationClass the {@code @SpringBootApplication} of a single-instance indexer
     * @param sharedSingletons the parent beans every child reuses, by bean name
     */
    public SpringInstanceContextFactory(Class<?> childApplicationClass, Map<String, Object> sharedSingletons) {
        this.childApplicationClass = childApplicationClass;
        this.sharedSingletons = Map.copyOf(sharedSingletons);
    }

    @Override
    public RunningInstance start(InstanceDefinition definition) {
        SpringApplication application = new SpringApplicationBuilder(childApplicationClass)
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.OFF)
                .registerShutdownHook(false)
                .initializers(new InstanceContextInitializer(definition, sharedSingletons))
                .build();
        application.setListeners(withoutLoggingListener(application.getListeners()));
        ConfigurableApplicationContext context = application.run();
        return new SpringRunningInstance(context);
    }

    /**
     * @param listeners the listeners of a child application
     * @return the same listeners without the one that initialises the logging system
     */
    static List<ApplicationListener<?>> withoutLoggingListener(Iterable<ApplicationListener<?>> listeners) {
        List<ApplicationListener<?>> kept = new ArrayList<>();
        for (ApplicationListener<?> listener : listeners) {
            if (!(listener instanceof LoggingApplicationListener)) {
                kept.add(listener);
            }
        }
        return kept;
    }
}
