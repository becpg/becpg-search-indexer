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
package fr.becpg.search.indexer.startup;

import java.time.Clock;
import java.time.Duration;

import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.alfresco.indexing.shared.ElasticsearchProperties;

/**
 * Wiring of the {@link ContentIndexReadinessGate}, on by default and switched off with
 * {@code becpg.indexing.wait-for-mapping.enabled=false}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = StartupGateConfiguration.PREFIX, name = "enabled", matchIfMissing = true)
public class StartupGateConfiguration {

    static final String PREFIX = "becpg.indexing.wait-for-mapping";

    /**
     * @param client the upstream OpenSearch client
     * @param elasticsearchProperties gives the content index name
     * @param pollInterval delay between two reads of the mapping
     * @param timeout how long to wait before failing the start-up
     * @return the gate
     */
    @Bean
    public ContentIndexReadinessGate becpgContentIndexReadinessGate(OpenSearchClient client,
            ElasticsearchProperties elasticsearchProperties,
            @Value("${" + PREFIX + ".poll-interval:PT2S}") Duration pollInterval,
            @Value("${" + PREFIX + ".timeout:PT30M}") Duration timeout) {
        return new ContentIndexReadinessGate(new OpenSearchContentIndexMappingProbe(client), elasticsearchProperties::getIndexName,
                new ContentIndexReadinessGate.GateTiming(pollInterval, timeout, Clock.systemUTC(), d -> Thread.sleep(d.toMillis())));
    }
}
