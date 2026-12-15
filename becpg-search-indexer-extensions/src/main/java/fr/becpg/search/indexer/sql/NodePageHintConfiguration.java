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

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Puts {@link HintingDataSource} behind every {@link JdbcTemplate}, which is what the upstream database connector reads
 * the nodes with. On by default, off with {@code becpg.indexing.node-page-hint.enabled=false} (MySQL only: the hints
 * are MySQL 8 optimizer hints, ignored as comments elsewhere).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "becpg.indexing.node-page-hint", name = "enabled", matchIfMissing = true)
public class NodePageHintConfiguration {

    /**
     * @return the post-processor wrapping the data source of the JDBC templates
     */
    @Bean
    public static BeanPostProcessor becpgNodePageHintPostProcessor() {
        return new BeanPostProcessor() {

            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof JdbcTemplate template && template.getDataSource() != null
                        && !(template.getDataSource() instanceof HintingDataSource)) {
                    template.setDataSource(new HintingDataSource(template.getDataSource()));
                }
                return bean;
            }
        };
    }
}
