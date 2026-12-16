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

import org.springframework.batch.infrastructure.item.ItemWriter;

import org.alfresco.reindexing.model.ReindexingEvent;

/**
 * Builds the writer of the ACL reindex step. A factory rather than an {@code ItemWriter} bean, so the
 * upstream by-type injection of its {@code writer} bean keeps a single candidate.
 */
@FunctionalInterface
public interface AclMetadataWriterFactory {

    /**
     * @return a writer of the node metadata fields, {@code READER} / {@code DENIED} included
     */
    ItemWriter<ReindexingEvent> create();
}
