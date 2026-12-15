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
package fr.becpg.search.indexer.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class TenantResolverTest {

    private final TenantStoreReader reader = mock(TenantStoreReader.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-15T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void readsNoStoreWhenTheRepositoryHasNoTenant() {
        TenantResolver resolver = new TenantResolver(reader, Duration.ofHours(1), clock);

        assertThat(resolver.tenantsOf(List.of(1L, 2L))).isEmpty();
        assertThat(resolver.tenantsOf(List.of(3L))).isEmpty();
        verify(reader, times(1)).hasTenantStores();
        verify(reader, never()).storeIdentifiersOf(anyCollection());
    }

    @Test
    void keepsOnlyTheTenantNodes() {
        when(reader.hasTenantStores()).thenReturn(true);
        when(reader.storeIdentifiersOf(List.of(1L, 2L))).thenReturn(Map.of(1L, "SpacesStore", 2L, "@acme@SpacesStore"));
        TenantResolver resolver = new TenantResolver(reader, Duration.ofHours(1), clock);

        assertThat(resolver.tenantsOf(List.of(1L, 2L))).containsExactly(Map.entry(2L, "acme"));
    }

    @Test
    void checksTheStoresAgainAfterTheInterval() {
        MovableClock movable = new MovableClock();
        TenantResolver resolver = new TenantResolver(reader, Duration.ofHours(1), movable);
        resolver.tenantsOf(List.of(1L));

        movable.now = movable.now.plus(Duration.ofHours(1));
        resolver.tenantsOf(List.of(1L));

        verify(reader, times(2)).hasTenantStores();
    }

    @Test
    void ignoresAnEmptyChunk() {
        assertThat(new TenantResolver(reader, Duration.ofHours(1), clock).tenantsOf(List.of())).isEmpty();
        verify(reader, never()).hasTenantStores();
    }

    private static final class MovableClock extends Clock {

        private Instant now = Instant.parse("2026-12-15T10:00:00Z");

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
