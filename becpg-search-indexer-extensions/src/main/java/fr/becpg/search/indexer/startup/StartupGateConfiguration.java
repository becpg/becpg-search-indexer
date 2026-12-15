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
