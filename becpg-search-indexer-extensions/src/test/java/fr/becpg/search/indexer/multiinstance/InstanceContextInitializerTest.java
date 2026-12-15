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

import static fr.becpg.search.indexer.multiinstance.InstanceTestDefinitions.definition;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.logging.LoggingApplicationListener;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.support.GenericApplicationContext;

class InstanceContextInitializerTest {

    @Test
    void putsTheOverlayFirstAndRegistersTheSharedSingletons() {
        Object sharedClient = new Object();
        GenericApplicationContext context = new GenericApplicationContext();
        context.getEnvironment().getSystemProperties().put("elasticsearch.indexName", "from-process");

        new InstanceContextInitializer(definition("inst1"), Map.of("elasticsearch", sharedClient)).initialize(context);

        assertThat(context.getEnvironment().getProperty("elasticsearch.indexName")).isEqualTo("becpg-inst1");
        assertThat(context.getBeanFactory().getSingleton("elasticsearch")).isSameAs(sharedClient);
    }

    @Test
    void removesOnlyTheLoggingListener() {
        ApplicationListener<ContextRefreshedEvent> other = event -> {
        };
        List<ApplicationListener<?>> listeners = List.of(new LoggingApplicationListener(), other);

        assertThat(SpringInstanceContextFactory.withoutLoggingListener(listeners)).containsExactly(other);
    }
}
