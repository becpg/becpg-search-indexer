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

/**
 * Starts the child context of an instance.
 */
@FunctionalInterface
public interface InstanceContextFactory {

    /**
     * Starts a child and returns once it is refreshed (its continuous indexing then runs on its own threads).
     *
     * @param definition the registry entry
     * @return the running child
     * @throws RuntimeException when the child cannot start
     */
    RunningInstance start(InstanceDefinition definition);
}
