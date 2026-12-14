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
package fr.becpg.search.indexer.assoc;

import java.util.List;

import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import org.alfresco.indexing.shared.ElasticsearchProperties;
import org.alfresco.indexing.shared.config.FilteringConfig;
import org.alfresco.reindexing.config.PrefixNamespaceConfig;

/**
 * Wiring of the peer association indexing, switched off with {@code becpg.assoc.enabled=false}.
 * <p>
 * Reuses the upstream beans: the {@link JdbcTemplate} on the repository database (the primary {@code dataSource}), the {@link OpenSearchClient}, {@link ElasticsearchProperties#getIndexName()}, {@link PrefixNamespaceConfig} and the field exclusion list of {@link FilteringConfig}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = AssociationIndexingProperties.PREFIX, name = AssociationIndexingProperties.ENABLED,
        havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AssociationIndexingProperties.class)
public class AssociationIndexingConfiguration {

    /**
     * Static so the post-processor is registered before the other beans are created.
     *
     * @param enricher the association enricher, resolved lazily
     * @param cleaner the stale field remover, resolved lazily
     * @return the post-processor wrapping the upstream {@code writer} bean
     */
    @Bean
    public static AssociationWriterPostProcessor becpgAssociationWriterPostProcessor(ObjectProvider<AssociationEnricher> enricher,
            ObjectProvider<StaleAssociationCleaner> cleaner) {
        return new AssociationWriterPostProcessor(enricher, cleaner);
    }

    /**
     * @param jdbcTemplate the template on the repository database
     * @param properties the association settings
     * @return the association reader
     */
    @Bean
    public NodeAssociationReader becpgNodeAssociationReader(JdbcTemplate jdbcTemplate, AssociationIndexingProperties properties) {
        NodeAssociationQuery query = new NodeAssociationQuery(properties.getTargetStore(), properties.getQueryBatchSize());
        return new NodeAssociationReader(new NamedParameterJdbcTemplate(jdbcTemplate), query);
    }

    /**
     * @param prefixNamespaceConfig the upstream namespace prefix mapping
     * @param filteringConfig the upstream field exclusion list, when configured
     * @param properties the association settings
     * @return the field and value builder
     */
    @Bean
    public AssociationValueAssembler becpgAssociationValueAssembler(PrefixNamespaceConfig prefixNamespaceConfig,
            ObjectProvider<FilteringConfig> filteringConfig, AssociationIndexingProperties properties) {
        FilteringConfig filtering = filteringConfig.getIfAvailable();
        List<String> excludedNames = filtering == null ? List.of() : filtering.getFields();
        return new AssociationValueAssembler(prefixNamespaceConfig, properties.getValueFormat(), excludedNames);
    }

    /**
     * @param openSearchClient the upstream search engine client
     * @return the search engine calls of the association indexing
     */
    @Bean
    public AssociationIndexGateway becpgAssociationIndexGateway(OpenSearchClient openSearchClient) {
        return new OpenSearchAssociationIndexGateway(openSearchClient);
    }

    /**
     * @param gateway the search engine calls
     * @param elasticsearchProperties the upstream index settings
     * @param properties the association settings
     * @return the mapping registrar
     */
    @Bean
    public AssociationMappingRegistrar becpgAssociationMappingRegistrar(AssociationIndexGateway gateway,
            ElasticsearchProperties elasticsearchProperties, AssociationIndexingProperties properties) {
        AssociationMappingRegistrar.RegistrarSettings settings = new AssociationMappingRegistrar.RegistrarSettings(
                properties.getTotalFieldsLimit(), properties.getTotalFieldsHeadroom(), properties.getIdentityCheckIntervalMs());
        return new AssociationMappingRegistrar(gateway, elasticsearchProperties::getIndexName, settings, System::currentTimeMillis);
    }

    /**
     * @param gateway the search engine calls
     * @param elasticsearchProperties the upstream index settings
     * @param registrar the mapping registrar
     * @return the stale field remover
     */
    @Bean
    public StaleAssociationCleaner becpgStaleAssociationCleaner(AssociationIndexGateway gateway,
            ElasticsearchProperties elasticsearchProperties, AssociationMappingRegistrar registrar) {
        return new StaleAssociationCleaner(gateway, elasticsearchProperties::getIndexName, registrar);
    }

    /**
     * @param reader the association reader
     * @param assembler the field and value builder
     * @param registrar the mapping registrar
     * @param cleaner the stale field remover
     * @param properties the association settings
     * @return the chunk enricher
     */
    @Bean
    public AssociationEnricher becpgAssociationEnricher(NodeAssociationReader reader, AssociationValueAssembler assembler,
            AssociationMappingRegistrar registrar, StaleAssociationCleaner cleaner, AssociationIndexingProperties properties) {
        return new AssociationEnricher(reader, assembler, registrar, cleaner, properties.isClearStaleFields());
    }
}
