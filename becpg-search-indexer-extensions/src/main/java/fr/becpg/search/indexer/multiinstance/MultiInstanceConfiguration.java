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

import java.nio.file.Path;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.opensearch.client.RestClient;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.ClassUtils;

import fr.becpg.search.indexer.admin.InstanceDirectory;

/**
 * Beans of the multi-instance parent process: the registry loader, the life cycle manager, the child factory and the instance directory of the admin API.
 * <p>
 * Only {@link BecpgMultiInstanceIndexerApp} scans this package: the single-instance application never creates these beans.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MultiInstanceProperties.class)
public class MultiInstanceConfiguration {

    /** Bean name of the upstream OpenSearch client, reused in every child. */
    static final String OPENSEARCH_CLIENT_BEAN = "elasticsearch";

    /** Bean name of the upstream low-level REST client, reused in every child. */
    static final String REST_CLIENT_BEAN = "elasticsearchRestClient";

    private static final String LIFECYCLE_THREAD_PREFIX = "becpg-instance-lifecycle-";
    private static final Clock CLOCK = Clock.systemUTC();

    /**
     * @param properties the multi-instance settings
     * @param openSearchClient the parent OpenSearch client
     * @param restClient the parent low-level REST client
     * @return the factory of the child contexts
     */
    @Bean
    public InstanceContextFactory becpgInstanceContextFactory(MultiInstanceProperties properties,
            ObjectProvider<OpenSearchClient> openSearchClient, ObjectProvider<RestClient> restClient) {
        Map<String, Object> shared = new HashMap<>();
        openSearchClient.ifAvailable(client -> shared.put(OPENSEARCH_CLIENT_BEAN, client));
        restClient.ifAvailable(client -> shared.put(REST_CLIENT_BEAN, client));
        Class<?> childClass = ClassUtils.resolveClassName(properties.getChildApplicationClass(), null);
        return new SpringInstanceContextFactory(childClass, shared);
    }

    /**
     * @param becpgInstanceContextFactory the child factory
     * @param properties the multi-instance settings
     * @return the life cycle manager, which stops every child when the process stops
     */
    @Bean(destroyMethod = "shutdown")
    public InstanceLifecycleManager becpgInstanceLifecycleManager(InstanceContextFactory becpgInstanceContextFactory,
            MultiInstanceProperties properties) {
        StartRetryPolicy retryPolicy = new StartRetryPolicy(properties.getStartRetryInitialDelay(),
                properties.getStartRetryMaxDelay());
        return new InstanceLifecycleManager(becpgInstanceContextFactory, lifecycleExecutor(properties.getStartParallelism()),
                new InstanceLifecycleManager.LifecycleSettings(retryPolicy, properties.getStopTimeout()), CLOCK);
    }

    /**
     * @param becpgInstanceLifecycleManager applies each registry
     * @param properties the multi-instance settings
     * @return the registry loader, already polling
     */
    @Bean(destroyMethod = "shutdown")
    public InstanceRegistryLoader becpgInstanceRegistryLoader(InstanceLifecycleManager becpgInstanceLifecycleManager,
            MultiInstanceProperties properties) {
        InstanceRegistryLoader loader = new InstanceRegistryLoader(new FileRegistrySource(Path.of(properties.getRegistryFile())),
                new InstanceRegistryParser(), becpgInstanceLifecycleManager, CLOCK);
        loader.start(properties.getPollInterval());
        return loader;
    }

    /**
     * @param becpgInstanceLifecycleManager the children
     * @param becpgInstanceRegistryLoader the registry health
     * @param properties the multi-instance settings, giving the default instance
     * @return the instances served by the admin API
     */
    @Bean
    public InstanceDirectory becpgMultiInstanceDirectory(InstanceLifecycleManager becpgInstanceLifecycleManager,
            InstanceRegistryLoader becpgInstanceRegistryLoader, MultiInstanceProperties properties) {
        return new MultiInstanceDirectory(becpgInstanceLifecycleManager, becpgInstanceRegistryLoader,
                properties.getDefaultInstance());
    }

    private static ExecutorService lifecycleExecutor(int parallelism) {
        AtomicInteger counter = new AtomicInteger();
        return Executors.newFixedThreadPool(Math.max(1, parallelism), runnable -> {
            Thread thread = new Thread(runnable, LIFECYCLE_THREAD_PREFIX + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }
}
