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
