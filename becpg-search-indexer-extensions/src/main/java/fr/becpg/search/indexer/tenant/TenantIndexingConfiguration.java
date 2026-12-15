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
package fr.becpg.search.indexer.tenant;

import java.time.Clock;
import java.time.Duration;

import org.alfresco.indexing.shared.ElasticsearchProperties;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Wiring of the {@value TenantDomain#FIELD} field, on by default and switched off with {@code becpg.tenant.enabled=false}.
 * <ul>
 * <li>{@code becpg.tenant.store-check-interval} (default {@code PT1H}): how often the existence of tenant stores is checked again;</li>
 * <li>{@code becpg.tenant.query-batch-size} (default 1000): the most node ids per store query.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = TenantIndexingConfiguration.PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
public class TenantIndexingConfiguration {

    static final String PREFIX = "becpg.tenant";

    /**
     * Static so the post-processor is registered before the other beans are created.
     *
     * @param resolver the tenant resolver, resolved lazily
     * @param registrar the mapping registrar, resolved lazily
     * @return the post-processor decorating the upstream writer and fields post-processor
     */
    @Bean
    public static TenantPostProcessor becpgTenantPostProcessor(ObjectProvider<TenantResolver> resolver,
            ObjectProvider<TenantMappingRegistrar> registrar) {
        return new TenantPostProcessor(resolver, registrar);
    }

    /**
     * @param jdbcTemplate the template on the repository database
     * @param storeCheckInterval how often the existence of tenant stores is checked again
     * @param batchSize the most node ids per store query
     * @return the tenant resolver
     */
    @Bean
    public TenantResolver becpgTenantResolver(JdbcTemplate jdbcTemplate,
            @Value("${" + PREFIX + ".store-check-interval:PT1H}") Duration storeCheckInterval,
            @Value("${" + PREFIX + ".query-batch-size:1000}") int batchSize) {
        TenantStoreReader reader = new TenantStoreReader(new NamedParameterJdbcTemplate(jdbcTemplate), batchSize);
        return new TenantResolver(reader, storeCheckInterval, Clock.systemUTC());
    }

    /**
     * @param openSearchClient the upstream OpenSearch client
     * @param elasticsearchProperties gives the node index name
     * @return the mapping registrar
     */
    @Bean
    public TenantMappingRegistrar becpgTenantMappingRegistrar(OpenSearchClient openSearchClient,
            ElasticsearchProperties elasticsearchProperties) {
        return new TenantMappingRegistrar(new OpenSearchTenantMappingGateway(openSearchClient),
                elasticsearchProperties::getIndexName);
    }
}
