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
package fr.becpg.search.indexer.assoc;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AssociationValueFormatTest {

    private static final String UUID = "3b1c2f4e-0000-4000-8000-000000000001";

    @Test
    void nodeRefFormatWritesTheFullReference() {
        assertThat(AssociationValueFormat.NODEREF.format("workspace", "SpacesStore", UUID))
                .isEqualTo("workspace://SpacesStore/" + UUID);
    }

    @Test
    void uuidFormatWritesTheBareUuid() {
        assertThat(AssociationValueFormat.UUID.format("workspace", "SpacesStore", UUID)).isEqualTo(UUID);
    }
}
