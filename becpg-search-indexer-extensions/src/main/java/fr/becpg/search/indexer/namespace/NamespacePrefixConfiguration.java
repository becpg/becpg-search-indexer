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
package fr.becpg.search.indexer.namespace;

import java.net.http.HttpClient;

import org.alfresco.reindexing.config.PrefixNamespaceConfig;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Wiring of the namespace prefixes read from the repository: on by default when {@code alfresco.repository.url} is set, switched off with {@code becpg.namespaces.from-repository=false} (the prefix file alone is then used, as upstream).
 * <p>
 * Reuses the repository URL and the search shared secret of the content text ({@code alfresco.content.transform.sharedSecret}).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression("${becpg.namespaces.from-repository:true} and '${alfresco.repository.url:}' != ''")
@EnableConfigurationProperties(NamespacePrefixProperties.class)
public class NamespacePrefixConfiguration {

    private static final String REPOSITORY_URL = "alfresco.repository.url";
    private static final String SHARED_SECRET = "alfresco.content.transform.sharedSecret";
    private static final String PREFIXES_FILE = "alfresco.reindex.prefixes-file";

    /**
     * @param prefixNamespaceConfig the upstream prefix map, replaced by the merged one
     * @param properties the refresh settings
     * @param environment gives the repository URL, the shared secret and the prefix file
     * @return the refresher, also asked for the namespaces the prefix map does not know yet
     */
    @Bean
    public NamespacePrefixRefresher becpgNamespacePrefixRefresher(PrefixNamespaceConfig prefixNamespaceConfig,
            NamespacePrefixProperties properties, Environment environment) {
        String repositoryUrl = environment.getProperty(REPOSITORY_URL, "");
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(properties.getTimeout()).build();
        RepositoryModelClient client = new RepositoryModelClient(httpClient, repositoryUrl,
                environment.getProperty(SHARED_SECRET, ""), properties.getTimeout());
        NamespacePrefixRefresher.RefreshSchedule schedule = new NamespacePrefixRefresher.RefreshSchedule(repositoryUrl,
                properties.getRefreshInterval(), properties.getRetryInterval());
        NamespacePrefixRefresher refresher = new NamespacePrefixRefresher(new RepositoryNamespaceCatalog(client),
                PrefixFileReader.read(environment.getProperty(PREFIXES_FILE)), prefixNamespaceConfig::setPrefixUriMap, schedule);
        prefixNamespaceConfig.setUnknownNamespaceResolver(refresher::resolveUnknown);
        return refresher;
    }
}
