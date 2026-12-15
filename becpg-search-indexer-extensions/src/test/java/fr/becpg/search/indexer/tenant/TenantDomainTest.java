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

import org.junit.jupiter.api.Test;

class TenantDomainTest {

    @Test
    void readsTheTenantOfATenantStore() {
        assertThat(TenantDomain.ofStoreIdentifier("@acme@SpacesStore")).isEqualTo("acme");
        assertThat(TenantDomain.ofStoreIdentifier("@acme.com@SpacesStore")).isEqualTo("acme.com");
    }

    @Test
    void readsTheDefaultDomainOfAnyOtherStore() {
        assertThat(TenantDomain.ofStoreIdentifier("SpacesStore")).isEqualTo(TenantDomain.DEFAULT);
        assertThat(TenantDomain.ofStoreIdentifier("@@SpacesStore")).isEqualTo(TenantDomain.DEFAULT);
        assertThat(TenantDomain.ofStoreIdentifier("@broken")).isEqualTo(TenantDomain.DEFAULT);
        assertThat(TenantDomain.ofStoreIdentifier(null)).isEqualTo(TenantDomain.DEFAULT);
        assertThat(TenantDomain.ofStoreIdentifier("")).isEqualTo(TenantDomain.DEFAULT);
    }
}
