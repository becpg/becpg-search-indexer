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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

class AwaitRegistryTest {

    private static final long MARGIN = 2_000L;

    private final AwaitRegistry<String> registry = new AwaitRegistry<>(2);

    @Test
    void satisfiedOnceWatermarkPassesCommitTimePlusMargin() {
        AwaitRegistry.Waiter<String> waiter = new AwaitRegistry.Waiter<>(10_000L, 0L, 60_000L, "a");
        registry.tryRegister(waiter);

        assertTrue(registry.resolve(OptionalLong.of(12_000L), 1_000L, MARGIN).satisfied().isEmpty());
        AwaitRegistry.Resolution<String> resolution = registry.resolve(OptionalLong.of(12_001L), 1_000L, MARGIN);

        assertEquals(List.of(waiter), resolution.satisfied());
        assertEquals(0, registry.size());
    }

    @Test
    void watermarkOfACycleStartedBeforeTheRequestDoesNotSatisfyIt() {
        AwaitRegistry.Waiter<String> waiter = new AwaitRegistry.Waiter<>(10_000L, 13_000L, 60_000L, "a");
        registry.tryRegister(waiter);

        assertTrue(registry.resolve(OptionalLong.of(12_500L), 13_000L, MARGIN).satisfied().isEmpty());
        assertEquals(List.of(waiter), registry.resolve(OptionalLong.of(13_001L), 14_000L, MARGIN).satisfied());
    }

    @Test
    void waitsForTheAclTrackerToo() {
        AwaitRegistry.Waiter<String> waiter = new AwaitRegistry.Waiter<>(10_000L, 0L, 60_000L, "a");
        registry.tryRegister(waiter);

        AwaitRegistry.Progress aclBehind = new AwaitRegistry.Progress(OptionalLong.of(20_000L), epochMs -> epochMs < 11_000L);
        assertTrue(registry.resolve(aclBehind, 1_000L, MARGIN).satisfied().isEmpty());
        AwaitRegistry.Progress aclCaughtUp = new AwaitRegistry.Progress(OptionalLong.of(20_000L), epochMs -> epochMs < 13_000L);
        assertEquals(List.of(waiter), registry.resolve(aclCaughtUp, 1_000L, MARGIN).satisfied());
    }

    @Test
    void expiresAfterDeadline() {
        AwaitRegistry.Waiter<String> waiter = new AwaitRegistry.Waiter<>(10_000L, 0L, 5_000L, "a");
        registry.tryRegister(waiter);

        AwaitRegistry.Resolution<String> resolution = registry.resolve(OptionalLong.empty(), 5_000L, MARGIN);

        assertEquals(List.of(waiter), resolution.expired());
        assertTrue(resolution.satisfied().isEmpty());
    }

    @Test
    void satisfiedWinsOverExpiredInSameTick() {
        AwaitRegistry.Waiter<String> waiter = new AwaitRegistry.Waiter<>(10_000L, 0L, 5_000L, "a");
        registry.tryRegister(waiter);

        AwaitRegistry.Resolution<String> resolution = registry.resolve(OptionalLong.of(20_000L), 9_000L, MARGIN);

        assertEquals(List.of(waiter), resolution.satisfied());
    }

    @Test
    void refusesBeyondCapacity() {
        assertTrue(registry.tryRegister(new AwaitRegistry.Waiter<>(1L, 0L, 1L, "a")));
        assertTrue(registry.tryRegister(new AwaitRegistry.Waiter<>(1L, 0L, 1L, "b")));
        assertFalse(registry.tryRegister(new AwaitRegistry.Waiter<>(1L, 0L, 1L, "c")));
    }

    @Test
    void removeDropsOnlyTheGivenWaiter() {
        AwaitRegistry.Waiter<String> first = new AwaitRegistry.Waiter<>(1L, 0L, 1L, "a");
        registry.tryRegister(first);
        registry.tryRegister(new AwaitRegistry.Waiter<>(1L, 0L, 1L, "b"));

        registry.remove(first);

        assertEquals(1, registry.size());
    }

    @Test
    void needsACycleOnceACycleStartedNowWouldCoverTheCommit() {
        registry.tryRegister(new AwaitRegistry.Waiter<>(10_000L, 10_100L, 60_000L, "a"));

        assertFalse(registry.needsCycle(Long.MIN_VALUE, 10_900L, 1_000L));
        assertTrue(registry.needsCycle(Long.MIN_VALUE, 11_001L, 1_000L));
    }

    @Test
    void needsNoNewCycleOnceOneWasRequestedAfterTheCommit() {
        registry.tryRegister(new AwaitRegistry.Waiter<>(10_000L, 10_100L, 60_000L, "a"));

        assertFalse(registry.needsCycle(11_050L, 11_200L, 1_000L));
        assertTrue(registry.needsCycle(11_000L, 11_200L, 1_000L));
    }

    @Test
    void needsNoCycleWithoutWaiter() {
        assertFalse(registry.needsCycle(Long.MIN_VALUE, 11_200L, 1_000L));
    }
}
