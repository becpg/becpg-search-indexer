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
package fr.becpg.search.indexer.embedding;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;

import org.opensearch.client.opensearch.OpenSearchClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import org.alfresco.indexing.shared.ElasticsearchProperties;

import fr.becpg.search.indexer.assoc.OpenSearchAssociationIndexGateway;
import fr.becpg.search.indexer.closure.EntityDocumentGateway;
import fr.becpg.search.indexer.closure.EntityMappingRegistrar;
import fr.becpg.search.indexer.closure.OpenSearchEntityDocumentGateway;

/**
 * Wiring of the entity vectors, only with {@code becpg.embedding.enabled=true}: by default none of these beans exists, the
 * step writer is not decorated, no field is mapped and becpg-ai is never called.
 * <p>
 * The search engine collaborators are built here rather than shared with the data lists, so the two features are enabled
 * independently and the vector fields have their own mapping registrar.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = EmbeddingProperties.PREFIX, name = "enabled", havingValue = "true")
@EnableConfigurationProperties(EmbeddingProperties.class)
public class EmbeddingConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(EmbeddingConfiguration.class);
    private static final String REPOSITORY_URL = "alfresco.repository.url";
    private static final String SHARED_SECRET = "alfresco.content.transform.sharedSecret";

    /**
     * Static so the post-processor is registered before the other beans are created.
     *
     * @param factory builds the decorating writer, resolved lazily
     * @return the post-processor wrapping the upstream {@code writer} bean
     */
    @Bean
    public static EmbeddingWriterPostProcessor becpgEmbeddingWriterPostProcessor(
            ObjectProvider<EmbeddingWriterPostProcessor.EmbeddingWriterFactory> factory) {
        return new EmbeddingWriterPostProcessor(factory);
    }

    /**
     * @param properties the embedding settings
     * @return the queue between the indexing step and the worker
     */
    @Bean
    public EmbeddingQueue becpgEmbeddingQueue(EmbeddingProperties properties) {
        return new EmbeddingQueue(properties.getQueueCapacity(), properties.getOfferTimeoutMs());
    }

    /**
     * @param becpgEmbeddingQueue the embedding queue
     * @param properties the embedding settings
     * @return the factory of the decorating writer
     */
    @Bean
    public EmbeddingWriterPostProcessor.EmbeddingWriterFactory becpgEmbeddingWriterFactory(EmbeddingQueue becpgEmbeddingQueue,
            EmbeddingProperties properties) {
        return delegate -> new EmbeddingQueueingItemWriter(delegate, becpgEmbeddingQueue, new LinkedHashSet<>(properties.getEntityTypes()));
    }

    /**
     * @param openSearchClient the upstream search engine client
     * @param properties the embedding settings
     * @param environment gives the repository URL and the search shared secret
     * @return the processor of one batch
     */
    @Bean
    public EmbeddingProcessor becpgEmbeddingProcessor(OpenSearchClient openSearchClient, EmbeddingProperties properties,
            Environment environment) {
        EntityDocumentGateway gateway = new OpenSearchEntityDocumentGateway(openSearchClient);
        OpenSearchAssociationIndexGateway identityGateway = new OpenSearchAssociationIndexGateway(openSearchClient);
        EntityMappingRegistrar registrar = new EntityMappingRegistrar(gateway, identityGateway::readIndexIdentity,
                EmbeddingMappingBuilder.build(properties),
                new EntityMappingRegistrar.RegistrarSettings(properties.getIdentityCheckIntervalMs(), System::currentTimeMillis));
        EmbeddingClient client = new HttpEmbeddingClient(HttpClient.newHttpClient(), properties.getAiUrl(), properties.getAiToken(),
                Duration.ofMillis(properties.getRequestTimeoutMs()));
        EmbeddingTextBuilder textBuilder = new EmbeddingTextBuilder(properties.getTextFields(), properties.getMaxTextLength());
        EntityLabelEnricher enricher = labelEnricher(new OpenSearchLabelSourceGateway(openSearchClient), properties);
        LOGGER.info("Entity vectors: {} dimensions from {}, types {}, label sources {}", properties.getDimension(),
                properties.getAiUrl(), properties.getEntityTypes(), properties.getLabelSources());
        return new EmbeddingProcessor(new EmbeddingProcessor.Parts(gateway, registrar, client, textBuilder, properties.getDimension(),
                enricher, textSource(properties, environment)));
    }

    private static EntityTextSource textSource(EmbeddingProperties properties, Environment environment) {
        String repositoryUrl = environment.getProperty(REPOSITORY_URL, "");
        if (!EmbeddingProperties.TEXT_SOURCE_REPOSITORY.equalsIgnoreCase(properties.getTextSource())) {
            return null;
        }
        if (repositoryUrl.isBlank()) {
            LOGGER.warn("becpg.embedding.text-source=repository without alfresco.repository.url: the texts are read from the index");
            return null;
        }
        LOGGER.info("Entity vectors: texts per aspect from {}", repositoryUrl);
        return new RepositoryTextSource(HttpClient.newHttpClient(), repositoryUrl, environment.getProperty(SHARED_SECRET, ""),
                Duration.ofMillis(properties.getRequestTimeoutMs()), properties.getMaxTextLength());
    }

    /**
     * @param becpgEmbeddingQueue the embedding queue
     * @param openSearchClient the upstream search engine client
     * @param elasticsearchProperties the upstream index settings
     * @param properties the embedding settings
     * @return the backfill of the entities indexed before the vectors were enabled
     */
    @Bean
    public EmbeddingBackfill becpgEmbeddingBackfill(EmbeddingQueue becpgEmbeddingQueue, OpenSearchClient openSearchClient,
            ElasticsearchProperties elasticsearchProperties, EmbeddingProperties properties) {
        return new EmbeddingBackfill(new OpenSearchLabelSourceGateway(openSearchClient), becpgEmbeddingQueue,
                elasticsearchProperties::getIndexName, properties.getEntityTypes());
    }

    private static EntityLabelEnricher labelEnricher(LabelSourceGateway gateway, EmbeddingProperties properties) {
        if (properties.getLabelSources() == null || properties.getLabelSources().isEmpty()) {
            return null;
        }
        List<LabelSource> sources = properties.getLabelSources().stream().filter(spec -> !spec.isBlank()).map(LabelSource::parse)
                .toList();
        return new EntityLabelEnricher(gateway, new EntityLabelEnricher.Settings(sources, properties.getLabelFields(),
                properties.getLabelQualifierField(), properties.getLabelDescriptionField(), properties.getLabelMaxValues(),
                properties.getLabelMaxDescriptionLength()));
    }

    /**
     * @param becpgEmbeddingQueue the embedding queue
     * @param becpgEmbeddingProcessor the processor of one batch
     * @param openSearchClient the upstream search engine client
     * @param elasticsearchProperties the upstream index settings
     * @param properties the embedding settings
     * @return the worker, started with the application context
     */
    @Bean
    public EmbeddingWorker becpgEmbeddingWorker(EmbeddingQueue becpgEmbeddingQueue, EmbeddingProcessor becpgEmbeddingProcessor,
            OpenSearchClient openSearchClient, ElasticsearchProperties elasticsearchProperties, EmbeddingProperties properties) {
        RetryBackoff backoff = new RetryBackoff(properties.getMaxAttempts(), properties.getInitialBackoffMs(), properties.getMaxBackoffMs());
        EmbeddingWorker.WorkerSettings settings = new EmbeddingWorker.WorkerSettings(properties.getBatchSize(),
                properties.getPollIntervalMs(), backoff, Thread::sleep);
        return new EmbeddingWorker(becpgEmbeddingQueue, becpgEmbeddingProcessor, new OpenSearchKnnSupportProbe(openSearchClient),
                elasticsearchProperties::getIndexName, settings);
    }
}
