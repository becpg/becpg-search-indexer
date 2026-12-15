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
package fr.becpg.search.indexer.sql;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Puts {@link HintingDataSource} behind every {@link JdbcTemplate}, which is what the upstream database connector reads
 * the nodes with. On by default, off with {@code becpg.indexing.node-page-hint.enabled=false} (MySQL only: the hints
 * are MySQL 8 optimizer hints, ignored as comments elsewhere).
 * <p>
 * Installed once every singleton exists rather than by a bean post-processor: the {@code jdbcTemplate} bean is created
 * before the post-processors are registered. The connector keeps the same template instance and reads its data source
 * on every statement, so the jobs started after the context refresh go through the hints.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "becpg.indexing.node-page-hint", name = "enabled", matchIfMissing = true)
public class NodePageHintConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(NodePageHintConfiguration.class);

    /**
     * @param templates the JDBC templates of the application
     * @return the installer of the hinting data source
     */
    @Bean
    public SmartInitializingSingleton becpgNodePageHintInstaller(ObjectProvider<JdbcTemplate> templates) {
        return () -> {
            int installed = 0;
            for (JdbcTemplate template : templates) {
                if (template.getDataSource() != null && !(template.getDataSource() instanceof HintingDataSource)) {
                    template.setDataSource(new HintingDataSource(template.getDataSource()));
                    installed++;
                }
            }
            LOGGER.info("MySQL node page hints installed on {} JDBC template(s)", installed);
        };
    }
}
