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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import fr.becpg.search.indexer.admin.IndexerStateResolver.SchedulerView;

class IndexerStateResolverTest {

    @Test
    void adminJobWins() {
        assertEquals(IndexerStateResolver.REINDEXING,
                IndexerStateResolver.resolve(new SchedulerView(true, false, null), true));
    }

    @Test
    void oneShotWithoutScheduler() {
        assertEquals(IndexerStateResolver.ONE_SHOT,
                IndexerStateResolver.resolve(new SchedulerView(false, false, null), false));
    }

    @Test
    void pausedWhenStopped() {
        assertEquals(IndexerStateResolver.PAUSED,
                IndexerStateResolver.resolve(new SchedulerView(true, false, "progressing"), false));
    }

    @Test
    void pausingWhileAWindowStillRuns() {
        assertEquals(IndexerStateResolver.PAUSING,
                IndexerStateResolver.resolve(new SchedulerView(true, false, "progressing", true), false));
    }

    @Test
    void mapsMonitorStates() {
        assertEquals(IndexerStateResolver.RUNNING, resolveRunning("progressing"));
        assertEquals(IndexerStateResolver.RUNNING, resolveRunning(null));
        assertEquals(IndexerStateResolver.FAILING, resolveRunning("failing"));
        assertEquals(IndexerStateResolver.STUCK, resolveRunning("stuck"));
        assertEquals(IndexerStateResolver.STARTING, resolveRunning("starting"));
        assertEquals(IndexerStateResolver.UNKNOWN, resolveRunning("weird"));
    }

    private static String resolveRunning(String monitorState) {
        return IndexerStateResolver.resolve(new SchedulerView(true, true, monitorState), false);
    }
}
