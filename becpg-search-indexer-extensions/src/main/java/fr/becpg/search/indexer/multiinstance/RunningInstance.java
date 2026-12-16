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

/**
 * A started child context indexing one instance.
 */
public interface RunningInstance {

    /**
     * Looks up a bean of the child.
     *
     * @param <T> the bean type
     * @param type the bean type
     * @return the single bean of that type, or empty when the child has none (or several)
     */
    <T> Optional<T> bean(Class<T> type);

    /**
     * Closes the child: stops its continuous indexing (the running window ends first), its pools and threads.
     */
    void close();
}
