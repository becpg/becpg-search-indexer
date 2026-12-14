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

import java.util.Optional;

/**
 * Persistence of the ACL tracker watermark.
 */
public interface AclWatermarkStore {

    /**
     * @return the stored watermark, empty on the first run
     * @throws AclTrackingException if the store cannot be read
     */
    Optional<AclWatermark> read();

    /**
     * Stores the watermark, guarded against a concurrent writer.
     *
     * @param watermark the document to store
     * @throws AclWatermarkConflictException if another writer stored a watermark since the last read
     * @throws AclTrackingException if the store cannot be written
     */
    void write(AclWatermark watermark);
}
