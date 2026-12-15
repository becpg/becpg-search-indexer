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

import java.util.Map;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;

import fr.becpg.search.indexer.BecpgIndexerAutoConfiguration;
import fr.becpg.search.indexer.admin.AdminApiController;
import fr.becpg.search.indexer.admin.AdminWebConfiguration;

/**
 * Entry point of the multi-instance indexer: one process indexing every Alfresco repository of the registry ({@code becpg.indexer.multi-instance.registry-file}), each in its own child context (see {@code becpg/docs/multi-instance.md}).
 * <p>
 * The parent holds no Alfresco bean: it serves HTTP (admin API and UI for every child, see {@link AdminApiController}), owns the only OpenSearch client and runs the registry loader. Start it instead of {@code BatchIndexingApp}, for instance with {@code java -Dloader.main=fr.becpg.search.indexer.multiinstance.BecpgMultiInstanceIndexerApp -cp app.jar org.springframework.boot.loader.launch.PropertiesLauncher}. The single-instance application stays the default and is not affected.
 */
@SpringBootApplication(exclude = {DataSourceAutoConfiguration.class, BecpgIndexerAutoConfiguration.class})
@Import({AdminWebConfiguration.class, AdminApiController.class})
public class BecpgMultiInstanceIndexerApp {

    private static final String PARENT_PROPERTY_SOURCE = "becpg-multi-instance-parent";

    /**
     * Upstream {@code application.properties} settings that only make sense in a single-instance process: the liveness group
     * names {@code continuousReindexingMonitor}, which lives in each child, so the parent would refuse to start.
     */
    private static final Map<String, Object> PARENT_PROPERTIES = Map.of("management.endpoint.health.group.liveness.include",
            "livenessState");

    /**
     * Starts the parent process.
     *
     * @param args the command line
     */
    public static void main(String[] args) {
        new SpringApplicationBuilder(BecpgMultiInstanceIndexerApp.class).web(WebApplicationType.SERVLET)
                .initializers(context -> context.getEnvironment().getPropertySources()
                        .addFirst(new MapPropertySource(PARENT_PROPERTY_SOURCE, PARENT_PROPERTIES)))
                .run(args);
    }
}
