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

import java.util.Optional;

import org.springframework.context.ConfigurableApplicationContext;

/**
 * A child Spring Boot context indexing one instance.
 */
final class SpringRunningInstance implements RunningInstance {

    private final ConfigurableApplicationContext context;

    /**
     * @param context the refreshed child context
     */
    SpringRunningInstance(ConfigurableApplicationContext context) {
        this.context = context;
    }

    @Override
    public <T> Optional<T> bean(Class<T> type) {
        if (!context.isActive()) {
            return Optional.empty();
        }
        return Optional.ofNullable(context.getBeanProvider(type).getIfUnique());
    }

    @Override
    public void close() {
        context.close();
    }
}
