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
package fr.becpg.search.indexer.acl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Optional;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

class AclWindowPlannerTest {

    private static final long MINUTE = 60_000L;
    private final AclWindowPlanner planner = new AclWindowPlanner(Duration.ofMinutes(10), Duration.ofMinutes(30), Duration.ofMinutes(10));

    @Test
    void firstRunScansTheOverlapBeforeNow() {
        long now = 100 * MINUTE;

        AclWindowPlan plan = planner.plan(OptionalLong.empty(), now).orElseThrow();

        assertEquals(new AclChangeWindow(90 * MINUTE, now), plan.window());
        assertFalse(plan.catchingUp());
    }

    @Test
    void firstRunWithALongLookbackIsCaughtUpInWindows() {
        AclWindowPlanner lookbackPlanner = new AclWindowPlanner(Duration.ofMinutes(10), Duration.ofMinutes(30), Duration.ofHours(24));
        long now = 2000 * MINUTE;

        AclWindowPlan plan = lookbackPlanner.plan(OptionalLong.empty(), now).orElseThrow();

        assertEquals(new AclChangeWindow(now - 1440 * MINUTE, now - 1410 * MINUTE), plan.window());
        assertTrue(plan.catchingUp());
    }

    @Test
    void nextWindowStartsOverlapBeforeTheWatermarkAndEndsNow() {
        AclWindowPlan plan = planner.plan(OptionalLong.of(100 * MINUTE), 105 * MINUTE).orElseThrow();

        assertEquals(new AclChangeWindow(90 * MINUTE, 105 * MINUTE), plan.window());
        assertFalse(plan.catchingUp());
    }

    @Test
    void oldWatermarkIsCaughtUpWindowByWindowWithoutSkippingAnything() {
        AclWindowPlan plan = planner.plan(OptionalLong.of(100 * MINUTE), 1000 * MINUTE).orElseThrow();

        assertEquals(new AclChangeWindow(90 * MINUTE, 120 * MINUTE), plan.window());
        assertTrue(plan.catchingUp());
    }

    @Test
    void noWindowWhenTheClockIsBehindTheWindowStart() {
        Optional<AclWindowPlan> plan = planner.plan(OptionalLong.of(100 * MINUTE), 80 * MINUTE);

        assertTrue(plan.isEmpty());
    }

    @Test
    void maxWindowMustExceedTheOverlapOrTheWatermarkNeverMoves() {
        assertThrows(IllegalArgumentException.class, () -> new AclWindowPlanner(Duration.ofMinutes(10), Duration.ofMinutes(10), Duration.ZERO));
    }

    @Test
    void emptyWindowIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new AclChangeWindow(5L, 5L));
    }
}
