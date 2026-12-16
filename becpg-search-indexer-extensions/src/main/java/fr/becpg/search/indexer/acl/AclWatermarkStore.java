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
