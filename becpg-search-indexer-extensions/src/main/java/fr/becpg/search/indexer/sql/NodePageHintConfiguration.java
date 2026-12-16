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
package fr.becpg.search.indexer.sql;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.alfresco.database.connector.AlfrescoMetadataRepository;
import org.alfresco.database.connector.JdbcMetadataRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.framework.Advised;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Gives the upstream database connector a {@link HintingNamedParameterJdbcTemplate}. On by default, off with
 * {@code becpg.indexing.node-page-hint.enabled=false} (MySQL 8 optimizer hints, plain comments for other databases).
 * <p>
 * The connector repository is hidden behind its transaction and retry decorators (Spring AOP proxies), and its beans are created before
 * the post-processors are registered: once every singleton exists, the decorators are walked down to the
 * {@link JdbcMetadataRepository} and its named parameter template is replaced, keeping the same JDBC template so that
 * the statements stay in the transaction the decorators open.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "becpg.indexing.node-page-hint", name = "enabled", matchIfMissing = true)
public class NodePageHintConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(NodePageHintConfiguration.class);
    private static final String TEMPLATE_FIELD = "jdbcTemplate";
    private static final String UPSTREAM_PACKAGE = "org.alfresco.";
    private static final int MAX_DEPTH = 6;

    /**
     * @param repositories the connector repositories of the application
     * @return the installer of the hinting template
     */
    @Bean
    public SmartInitializingSingleton becpgNodePageHintInstaller(ObjectProvider<AlfrescoMetadataRepository> repositories) {
        return () -> {
            Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            int installed = 0;
            for (AlfrescoMetadataRepository repository : repositories) {
                int found = install(repository, visited, 0);
                LOGGER.info("Metadata repository bean {}: hints installed on {} connector repository(ies)",
                        repository.getClass().getName(), found);
                installed += found;
            }
            LOGGER.info("MySQL node page hints installed on {} metadata repository(ies)", installed);
        };
    }

    static int install(Object candidate, Set<Object> visited, int depth) {
        if (candidate == null || depth > MAX_DEPTH || !visited.add(candidate)) {
            return 0;
        }
        if (candidate instanceof JdbcMetadataRepository repository) {
            return hint(repository);
        }
        if (candidate instanceof Advised advised) {
            return install(targetOf(advised), visited, depth + 1);
        }
        if (Proxy.isProxyClass(candidate.getClass())) {
            return install(Proxy.getInvocationHandler(candidate), visited, depth + 1);
        }
        int installed = 0;
        for (Object delegate : upstreamFieldValues(candidate)) {
            installed += install(delegate, visited, depth + 1);
        }
        return installed;
    }

    private static Object targetOf(Advised advised) {
        try {
            return advised.getTargetSource().getTarget();
        } catch (Exception e) {
            LOGGER.debug("Cannot read the target of {}: {}", advised, e.getMessage());
            return null;
        }
    }

    private static int hint(JdbcMetadataRepository repository) {
        NamedParameterJdbcTemplate current = (NamedParameterJdbcTemplate) readField(repository, JdbcMetadataRepository.class,
                TEMPLATE_FIELD);
        if (current == null || current instanceof HintingNamedParameterJdbcTemplate) {
            return 0;
        }
        repository.setJdbcTemplate(new HintingNamedParameterJdbcTemplate(current.getJdbcOperations()));
        return 1;
    }

    private static List<Object> upstreamFieldValues(Object candidate) {
        List<Object> values = new ArrayList<>();
        for (Class<?> type = candidate.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && !field.getType().isPrimitive()) {
                    Object value = readField(candidate, type, field.getName());
                    if (value != null && (Proxy.isProxyClass(value.getClass()) || value.getClass().getName().startsWith(UPSTREAM_PACKAGE))) {
                        values.add(value);
                    }
                }
            }
        }
        return values;
    }

    private static Object readField(Object target, Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.debug("Cannot read {}.{}: {}", owner.getName(), name, e.getMessage());
            return null;
        }
    }
}
