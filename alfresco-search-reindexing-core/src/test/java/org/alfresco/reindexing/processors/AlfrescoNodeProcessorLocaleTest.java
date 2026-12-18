/*-
 * #%L
 * Alfresco Search Community :: Reindexing Core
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
package org.alfresco.reindexing.processors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Locale;

import org.junit.jupiter.api.Test;

// beCPG: test added by beCPG for the locale parsing of AlfrescoNodeProcessor
class AlfrescoNodeProcessorLocaleTest
{
    @Test
    void aPlainLocaleIsRead()
    {
        assertEquals(Locale.FRENCH, AlfrescoNodeProcessor.parseLocale("fr"));
        assertEquals(Locale.of("fr", "FR"), AlfrescoNodeProcessor.parseLocale("fr_FR"));
    }

    @Test
    void quotesAndEscapesAroundTheLocaleAreRemoved()
    {
        assertEquals(Locale.FRENCH, AlfrescoNodeProcessor.parseLocale("\"fr\""));
        assertEquals(Locale.FRENCH, AlfrescoNodeProcessor.parseLocale("\"\\\"fr\\\"\""));
    }

    @Test
    void anUnreadableLocaleGivesNull()
    {
        assertNull(AlfrescoNodeProcessor.parseLocale("fr-?-x"));
    }
}
