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
