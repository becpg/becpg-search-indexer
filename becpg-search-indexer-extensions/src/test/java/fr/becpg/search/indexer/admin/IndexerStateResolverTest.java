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
