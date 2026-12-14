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

import org.junit.jupiter.api.Test;

class AclTrackingPropertiesTest {

    private static final String UPSTREAM_STATE_INDEX = "instance-a-reindex-state";

    @Test
    void stateIndexDefaultsToTheUpstreamOne() {
        assertEquals(UPSTREAM_STATE_INDEX, new AclTrackingProperties().resolveStateIndexName(UPSTREAM_STATE_INDEX));
    }

    @Test
    void watermarkDocumentIsPerIndexedIndex() {
        AclTrackingProperties properties = new AclTrackingProperties();

        assertEquals("becpg-acl-watermark-instance-a", properties.resolveWatermarkDocumentId("instance-a"));
        assertEquals("becpg-acl-watermark-instance-b", properties.resolveWatermarkDocumentId("instance-b"));
    }

    @Test
    void explicitSettingsWin() {
        AclTrackingProperties properties = new AclTrackingProperties();
        properties.setStateIndexName("custom-state");
        properties.setWatermarkDocumentId("custom-id");

        assertEquals("custom-state", properties.resolveStateIndexName(UPSTREAM_STATE_INDEX));
        assertEquals("custom-id", properties.resolveWatermarkDocumentId("instance-a"));
    }
}
