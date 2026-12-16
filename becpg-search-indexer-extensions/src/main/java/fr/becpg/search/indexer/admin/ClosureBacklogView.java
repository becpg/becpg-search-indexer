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
package fr.becpg.search.indexer.admin;

import java.io.IOException;
import java.util.OptionalLong;

import fr.becpg.search.indexer.closure.ClosureBacklogDrainer;

/**
 * What the status needs from the closure backlog: how many entities still wait for their closure to be recomputed.
 */
@FunctionalInterface
public interface ClosureBacklogView {

    /** View of an indexer without closures: reports nothing. */
    ClosureBacklogView NONE = OptionalLong::empty;

    /**
     * @return the entities queued for the index of this instance, empty when the closures are disabled
     * @throws IOException if the backlog cannot be read
     */
    OptionalLong backlog() throws IOException;

    /**
     * @param drainer the closure backlog drainer, or {@code null} when the closures are disabled
     * @return the view of that drainer
     */
    static ClosureBacklogView of(ClosureBacklogDrainer drainer) {
        return drainer == null ? NONE : drainer::backlog;
    }
}
