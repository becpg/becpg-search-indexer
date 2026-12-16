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
package fr.becpg.search.indexer.datalist;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

import org.opensearch.client.opensearch.OpenSearchClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import org.alfresco.indexing.shared.ElasticsearchProperties;
import org.alfresco.reindexing.config.PrefixNamespaceConfig;

import fr.becpg.search.indexer.assoc.OpenSearchAssociationIndexGateway;
import fr.becpg.search.indexer.closure.CascadeBudget;
import fr.becpg.search.indexer.closure.ClosureBacklog;
import fr.becpg.search.indexer.closure.ClosureBacklogDrainer;
import fr.becpg.search.indexer.closure.ClosureCascade;
import fr.becpg.search.indexer.closure.ClosureFields;
import fr.becpg.search.indexer.closure.ClosureIndexingProperties;
import fr.becpg.search.indexer.closure.ClosureQuery;
import fr.becpg.search.indexer.closure.ClosureReader;
import fr.becpg.search.indexer.closure.EntityDocumentGateway;
import fr.becpg.search.indexer.closure.EntityDocumentWriter;
import fr.becpg.search.indexer.closure.EntityMappingRegistrar;
import fr.becpg.search.indexer.closure.OpenSearchClosureBacklog;
import fr.becpg.search.indexer.closure.OpenSearchEntityDocumentGateway;
import fr.becpg.search.indexer.embedding.EmbeddingProperties;
import fr.becpg.search.indexer.namespace.RepositoryModelClient;

/**
 * Wiring of the nested data lists ({@code becpg.datalist.enabled}) and of the closures ({@code becpg.closure.enabled}), both off by default.
 * <p>
 * Reuses the upstream beans like the association indexing: the {@link JdbcTemplate} on the repository database, the {@link OpenSearchClient}, {@link ElasticsearchProperties#getIndexName()} and {@link PrefixNamespaceConfig}. Two decorations plug into the step: the changed line recorder in front of the {@code processors} chain, the entity enrichment around the {@code writer}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression("${becpg.datalist.enabled:false} or ${becpg.closure.enabled:false}")
@EnableConfigurationProperties({ DatalistIndexingProperties.class, ClosureIndexingProperties.class })
public class DatalistIndexingConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(DatalistIndexingConfiguration.class);

    private static final String EMBEDDING_ENABLED = EmbeddingProperties.PREFIX + ".enabled";
    private static final String REPOSITORY_URL = "alfresco.repository.url";
    private static final String SHARED_SECRET = "alfresco.content.transform.sharedSecret";
    private static final Duration REPOSITORY_TIMEOUT = Duration.ofSeconds(30);
    private static final int BACKLOG_BULK_SIZE = 1_000;

    /**
     * Static so the post-processor is registered before the other beans are created.
     *
     * @param factory builds the decorating writer, resolved lazily
     * @return the post-processor wrapping the upstream {@code writer} bean
     */
    @Bean
    public static EntityWriterPostProcessor becpgEntityWriterPostProcessor(
            ObjectProvider<EntityWriterPostProcessor.EntityEnrichingItemWriterFactory> factory) {
        return new EntityWriterPostProcessor(factory);
    }

    /**
     * Static so the post-processor is registered before the other beans are created.
     *
     * @param recorder the changed line recorder, resolved lazily
     * @return the post-processor wrapping the upstream {@code processors} bean
     */
    @Bean
    public static LineRecordingPostProcessor becpgLineRecordingPostProcessor(ObjectProvider<ChangedLineRecorder> recorder) {
        return new LineRecordingPostProcessor(recorder);
    }

    /**
     * @param properties the data list settings
     * @return the nested list types, empty when the data lists are disabled
     */
    @Bean
    public DatalistModel becpgDatalistModel(DatalistIndexingProperties properties, Environment environment) {
        if (!properties.isEnabled()) {
            return DatalistModel.empty();
        }
        String repositoryUrl = environment.getProperty(REPOSITORY_URL, "");
        if (properties.isFromRepository() && !repositoryUrl.isBlank()) {
            HttpClient httpClient = HttpClient.newBuilder().connectTimeout(REPOSITORY_TIMEOUT).build();
            RepositoryModelClient client = new RepositoryModelClient(httpClient, repositoryUrl,
                    environment.getProperty(SHARED_SECRET, ""), REPOSITORY_TIMEOUT);
            try {
                DatalistModel model = new RepositoryDatalistModelLoader(client, properties.getRepositoryWait(),
                        properties.getRepositoryRetryInterval(), Thread::sleep).load(new DatalistModelBuilder.Selection(
                                properties.getRoots(), properties.getExcludedTypes(), properties.getIncludedTypes()));
                LOGGER.info("Nested data list types: {} (read from the content models of {}): {}", model.types().size(),
                        repositoryUrl, model.typeNames());
                return model;
            } catch (IOException e) {
                LOGGER.warn("Cannot build the nested data list types from the content models of {} ({}), falling back to '{}'",
                        repositoryUrl, e.getMessage(), properties.getFieldsFile());
            }
        }
        DatalistModel model = new DatalistModelParser().read(properties.getFieldsFile());
        LOGGER.info("Nested data list types: {} (read from '{}')", model.types().size(), properties.getFieldsFile());
        return model;
    }

    /**
     * @param becpgDatalistModel the nested list types
     * @param prefixNamespaceConfig the upstream namespace prefix mapping
     * @return the recorder of the lines whose change re-enriches their entity
     */
    @Bean
    public ChangedLineRecorder becpgChangedLineRecorder(DatalistModel becpgDatalistModel,
            PrefixNamespaceConfig prefixNamespaceConfig) {
        Set<String> lineTypes = new LinkedHashSet<>(becpgDatalistModel.typeNames());
        lineTypes.addAll(LineTypes.CLOSURE_LINE_TYPES);
        return new ChangedLineRecorder(lineTypes, prefixNamespaceConfig::prefixUriMapper);
    }

    /**
     * @param openSearchClient the upstream search engine client
     * @return the search engine calls of the entity enrichment
     */
    @Bean
    public EntityDocumentGateway becpgEntityDocumentGateway(OpenSearchClient openSearchClient) {
        return new OpenSearchEntityDocumentGateway(openSearchClient);
    }

    /**
     * @param gateway the search engine calls
     * @param openSearchClient the upstream search engine client, to read the index identity
     * @param becpgDatalistModel the nested list types
     * @param closureProperties the closure settings
     * @param properties the data list settings
     * @return the mapping registrar of the beCPG entity fields
     */
    @Bean
    public EntityMappingRegistrar becpgEntityMappingRegistrar(EntityDocumentGateway gateway, OpenSearchClient openSearchClient,
            DatalistModel becpgDatalistModel, ClosureIndexingProperties closureProperties, DatalistIndexingProperties properties) {
        OpenSearchAssociationIndexGateway identityGateway = new OpenSearchAssociationIndexGateway(openSearchClient);
        return new EntityMappingRegistrar(gateway, identityGateway::readIndexIdentity,
                new EntityMappingBuilder().build(becpgDatalistModel, closureProperties.isEnabled()),
                new EntityMappingRegistrar.RegistrarSettings(properties.getIdentityCheckIntervalMs(), System::currentTimeMillis));
    }

    /**
     * @param closureProperties the closure settings
     * @return the cascade budget of a cycle
     */
    @Bean
    public CascadeBudget becpgCascadeBudget(ClosureIndexingProperties closureProperties) {
        return new CascadeBudget(closureProperties.getCascadeLimit());
    }

    /**
     * @param openSearchClient the upstream search engine client
     * @param closureProperties the closure settings
     * @return the durable queue of the entities the cascade could not update within its budget
     */
    @Bean
    public ClosureBacklog becpgClosureBacklog(OpenSearchClient openSearchClient, ClosureIndexingProperties closureProperties) {
        return new OpenSearchClosureBacklog(openSearchClient, closureProperties.getBacklogIndex(),
                new OpenSearchClosureBacklog.BacklogSettings(BACKLOG_BULK_SIZE, System::currentTimeMillis));
    }

    /**
     * @param jdbcTemplate the template on the repository database
     * @param prefixNamespaceConfig the upstream namespace prefix mapping
     * @param properties the data list settings
     * @param closureProperties the closure settings
     * @param elasticsearchProperties the upstream index settings
     * @param parts the closure and search engine collaborators
     * @return the drainer of the closure backlog, started with the application context when the closures are enabled
     */
    @Bean(destroyMethod = "destroy")
    @ConditionalOnProperty(prefix = ClosureIndexingProperties.PREFIX, name = "enabled", havingValue = "true")
    public ClosureBacklogDrainer becpgClosureBacklogDrainer(JdbcTemplate jdbcTemplate,
            PrefixNamespaceConfig prefixNamespaceConfig, DatalistIndexingProperties properties,
            ClosureIndexingProperties closureProperties, ElasticsearchProperties elasticsearchProperties, SearchParts parts) {
        NamedParameterJdbcOperations jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
        QNameIdResolver resolver = new QNameIdResolver(jdbc, prefixNamespaceConfig::prefixUriMapper);
        ClosureBacklogDrainer.DrainParts drainParts = new ClosureBacklogDrainer.DrainParts(parts.closures().backlog(),
                closureReader(jdbc, properties), new EntityDocumentWriter(parts.gateway(), properties.getUpdateBatchSize()),
                () -> resolver.resolve(ClosureFields.requiredNames()).closureIds(), parts.registrar()::ensureMapping);
        return new ClosureBacklogDrainer(drainParts, elasticsearchProperties::getIndexName, new ClosureBacklogDrainer.DrainSettings(
                closureProperties.getBacklogDrainBatchSize(), closureProperties.getBacklogDrainInterval()));
    }

    /**
     * @param jdbcTemplate the template on the repository database
     * @param prefixNamespaceConfig the upstream namespace prefix mapping
     * @param becpgDatalistModel the nested list types
     * @param properties the data list settings
     * @param elasticsearchProperties the upstream index settings
     * @param parts the closure and search engine collaborators
     * @return the entity enrichment
     */
    @Bean
    public EntityEnrichment becpgEntityEnrichment(JdbcTemplate jdbcTemplate, PrefixNamespaceConfig prefixNamespaceConfig,
            DatalistModel becpgDatalistModel, DatalistIndexingProperties properties,
            ElasticsearchProperties elasticsearchProperties, SearchParts parts) {
        NamedParameterJdbcOperations jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
        DatalistLineReader lineReader = new DatalistLineReader(jdbc,
                new DatalistLineQuery(properties.getStore(), properties.getQueryBatchSize()), becpgDatalistModel,
                new NestedLineAssembler(becpgDatalistModel, properties.getMaxLinesPerEntity()));
        EntityDocumentWriter writer = new EntityDocumentWriter(parts.gateway(), properties.getUpdateBatchSize());
        RemovedNodeHandler removals = new RemovedNodeHandler(lineReader, parts.gateway(), writer, RemovedNodeHandler.RemovalSettings
                .of(becpgDatalistModel, parts.closures().enabled(), parts.embeddingEnabled()));
        EntityEnrichment.EnrichmentParts enrichmentParts = new EntityEnrichment.EnrichmentParts(
                new QNameIdResolver(jdbc, prefixNamespaceConfig::prefixUriMapper), lineReader,
                closureSupport(jdbc, properties, parts, writer), parts.registrar(), parts.gateway(), writer, removals);
        return new EntityEnrichment(enrichmentParts, elasticsearchProperties::getIndexName);
    }

    /**
     * @param gateway the search engine calls
     * @param registrar the mapping registrar
     * @param budget the cascade budget
     * @param backlog the closure backlog
     * @param closureProperties the closure settings
     * @param environment the settings, to know whether the entity vectors are written
     * @return the search engine collaborators of the enrichment
     */
    @Bean
    public SearchParts becpgEntitySearchParts(EntityDocumentGateway gateway, EntityMappingRegistrar registrar,
            CascadeBudget budget, ClosureBacklog backlog, ClosureIndexingProperties closureProperties, Environment environment) {
        boolean embedding = environment.getProperty(EMBEDDING_ENABLED, Boolean.class, Boolean.FALSE);
        ClosureParts closures = new ClosureParts(closureProperties.isEnabled(), budget, backlog,
                closureProperties.getBacklogLookupLimit());
        return new SearchParts(gateway, registrar, closures, embedding);
    }

    /**
     * @param becpgEntityEnrichment the entity enrichment
     * @param becpgChangedLineRecorder the changed line recorder
     * @param becpgCascadeBudget the cascade budget
     * @return the factory of the decorating writer
     */
    @Bean
    public EntityWriterPostProcessor.EntityEnrichingItemWriterFactory becpgEntityEnrichingItemWriterFactory(
            EntityEnrichment becpgEntityEnrichment, ChangedLineRecorder becpgChangedLineRecorder, CascadeBudget becpgCascadeBudget) {
        return delegate -> new EntityEnrichingItemWriter(delegate, becpgEntityEnrichment, becpgChangedLineRecorder,
                becpgCascadeBudget);
    }

    /**
     * The search engine collaborators of the enrichment.
     *
     * @param gateway the search engine calls
     * @param registrar the mapping registrar
     * @param closures the cascade settings
     * @param embeddingEnabled whether the entity vectors are written, so an archived entity loses them too
     */
    public record SearchParts(EntityDocumentGateway gateway, EntityMappingRegistrar registrar, ClosureParts closures,
            boolean embeddingEnabled) {
    }

    /**
     * The closure settings and collaborators of the cascade.
     *
     * @param enabled whether the closures are written
     * @param budget the cascade budget
     * @param backlog the durable queue of the entities beyond the budget
     * @param backlogLookupLimit the maximum number of entities one cascade lookup returns
     */
    public record ClosureParts(boolean enabled, CascadeBudget budget, ClosureBacklog backlog, int backlogLookupLimit) {
    }

    private static Optional<ClosureSupport> closureSupport(NamedParameterJdbcOperations jdbc,
            DatalistIndexingProperties properties, SearchParts parts, EntityDocumentWriter writer) {
        ClosureParts closures = parts.closures();
        if (!closures.enabled()) {
            return Optional.empty();
        }
        ClosureReader reader = closureReader(jdbc, properties);
        ClosureCascade.CascadeParts cascadeParts = new ClosureCascade.CascadeParts(reader, parts.gateway(), writer,
                closures.backlog());
        return Optional.of(new ClosureSupport(reader,
                new ClosureCascade(cascadeParts, closures.budget(), closures.backlogLookupLimit())));
    }

    private static ClosureReader closureReader(NamedParameterJdbcOperations jdbc, DatalistIndexingProperties properties) {
        return new ClosureReader(jdbc, new ClosureQuery(properties.getStore(), properties.getQueryBatchSize()));
    }
}
