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
package fr.becpg.search.indexer.admin;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * HTTP side of the admin API and UI: the access filter. Declared apart from the per-instance services of {@link AdminConfiguration}, so that the multi-instance parent, which serves the API for all its children, imports it without any Alfresco bean. Switched off with {@code becpg.admin.enabled=false}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = AdminProperties.PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AdminProperties.class)
public class AdminWebConfiguration {

    private static final String API_URL_PATTERN = "/becpg/*";
    private static final String UI_URL_PATTERN = AdminAccessFilter.UI_PATH_PREFIX + "/*";
    private static final String UI_ROOT_URL_PATTERN = AdminAccessFilter.UI_PATH_PREFIX;

    /**
     * Declares the {@link FilterRegistrationBean} of the admin feature.
     *
     * @param properties the admin settings holding the secret and the users
     * @return the bean
     */
    @Bean
    public FilterRegistrationBean<AdminAccessFilter> becpgAdminAccessFilter(AdminProperties properties) {
        FilterRegistrationBean<AdminAccessFilter> registration =
                new FilterRegistrationBean<>(new AdminAccessFilter(properties));
        registration.addUrlPatterns(API_URL_PATTERN, UI_URL_PATTERN, UI_ROOT_URL_PATTERN);
        registration.setAsyncSupported(true);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }
}
