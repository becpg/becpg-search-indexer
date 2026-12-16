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

import java.util.HashSet;

import org.springframework.util.ClassUtils;

import org.alfresco.database.connector.AlfrescoMetadataRepository;
import org.alfresco.database.connector.NodeParams;
import org.alfresco.reindexing.readers.AbstractAlfrescoNodeReader;

/**
 * Reads the nodes affected by the ACL changes of a window through the upstream connector
 * ({@code NodeParams.searchByIds}), so properties, ACL entries and paths are loaded exactly as in a
 * normal reindex.
 * <p>
 * No {@code PageReadFailureListener} is used on purpose: a failed page fails the step, the watermark
 * is not advanced and the whole window is retried, instead of leaving stale permissions behind a DLQ
 * entry that nobody drains. The cursor has already handed the failed page out, so once a page failed
 * every later read fails too: a retried or skipped read can never move on to the next page and leave
 * the failed one behind.
 */
public class AclChangedNodeItemReader extends AbstractAlfrescoNodeReader {

    private final AclChangedNodeIdCursor cursor;
    private volatile RuntimeException pageFailure;

    /**
     * @param metadataRepository upstream connector
     * @param cursor node ids to read
     */
    public AclChangedNodeItemReader(AlfrescoMetadataRepository metadataRepository, AclChangedNodeIdCursor cursor) {
        super(metadataRepository);
        this.cursor = cursor;
        setName(ClassUtils.getShortName(AclChangedNodeItemReader.class));
        // The cursor is its own state: a position restored by the superclass would not match it.
        setSaveState(false);
    }

    @Override
    protected void doReadPage() {
        if (pageFailure != null) {
            throw new AclTrackingException("A page of node ids of this window failed to be read, the window must be retried",
                    pageFailure);
        }
        try {
            super.doReadPage();
        } catch (RuntimeException e) {
            pageFailure = e;
            throw e;
        }
    }

    @Override
    protected NodeParams getParams() {
        return NodeParams.searchByIds(new HashSet<>(cursor.nextPage())).withArchive(true);
    }

    @Override
    protected boolean needMoreNodes() {
        return cursor.hasNextPage();
    }

    /**
     * A page of explicit ids comes back short when nodes were deleted meanwhile, which is not the end of
     * the data: only the cursor decides when the reader is done.
     */
    @Override
    protected boolean pagesUntilCursorExhausted() {
        return true;
    }
}
