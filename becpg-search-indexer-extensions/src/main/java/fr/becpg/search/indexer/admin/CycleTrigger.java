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

/**
 * Asks the continuous indexing to run a cycle now instead of waiting for its polling delay.
 */
@FunctionalInterface
public interface CycleTrigger {

    /** Trigger of an application without continuous indexing. */
    CycleTrigger NONE = () -> PokeOutcome.UNAVAILABLE;

    /**
     * Requests a cycle; never blocks and never runs two cycles at once.
     *
     * @return what became of the request
     */
    PokeOutcome poke();

    /**
     * What became of a cycle request.
     */
    enum PokeOutcome {

        /** A cycle was queued; it starts as soon as the running one, if any, ends. */
        TRIGGERED,

        /** A cycle was already queued and not started yet: it serves this request too. */
        COALESCED,

        /** No continuous indexing to trigger: one-shot mode, paused, or upstream internals not found. */
        UNAVAILABLE
    }
}
