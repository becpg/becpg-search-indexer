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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.OptionalLong;

import fr.becpg.search.indexer.acl.AclChangeRepository.NodePageRequest;

/**
 * Pages the ids of the nodes whose ACL was stamped by a change set of the window: change sets, then
 * their ACLs, then the nodes pointing at each ACL. At most one page of node ids, one page of ACL ids and
 * one page of change sets are held in memory, whatever the size of the tree an ACL change fans out to.
 * Not thread-safe: the reader that owns it serializes the calls.
 */
public class AclChangedNodeIdCursor {

    private static final long NO_ID = 0L;

    private final AclChangeRepository repository;
    private final AclChangeSetCursor changeSets;
    private final List<Long> storeIds;
    private final CursorPageSizes pageSizes;
    private final Deque<Long> pendingAclIds = new ArrayDeque<>();
    private long currentChangeSetId;
    private long lastAclId;
    private boolean changeSetAclsExhausted = true;
    private OptionalLong currentAclId = OptionalLong.empty();
    private long lastNodeId;
    private List<Long> bufferedPage = List.of();

    /**
     * @param repository ACL tables access
     * @param changeSets change sets of the window
     * @param storeIds indexed store ids; when empty, no node is returned
     * @param pageSizes node and ACL page sizes
     */
    public AclChangedNodeIdCursor(AclChangeRepository repository, AclChangeSetCursor changeSets, List<Long> storeIds,
            CursorPageSizes pageSizes) {
        this.repository = repository;
        this.changeSets = changeSets;
        this.storeIds = List.copyOf(storeIds);
        this.pageSizes = pageSizes;
    }

    /**
     * Fetches the next page if none is buffered yet. Calling it repeatedly does not skip pages.
     *
     * @return whether {@link #nextPage()} has a page to hand out
     */
    public boolean hasNextPage() {
        if (bufferedPage.isEmpty() && !storeIds.isEmpty()) {
            bufferedPage = fetchPage();
        }
        return !bufferedPage.isEmpty();
    }

    /**
     * @return the next page of node ids, never empty
     * @throws NoSuchElementException when the window is exhausted
     */
    public List<Long> nextPage() {
        if (!hasNextPage()) {
            throw new NoSuchElementException("No more nodes for the ACL change window");
        }
        List<Long> page = bufferedPage;
        bufferedPage = List.of();
        return page;
    }

    private List<Long> fetchPage() {
        List<Long> page = new ArrayList<>(pageSizes.nodes());
        while (page.size() < pageSizes.nodes() && selectCurrentAcl()) {
            page.addAll(readNodesOfCurrentAcl(pageSizes.nodes() - page.size()));
        }
        return page;
    }

    private List<Long> readNodesOfCurrentAcl(int limit) {
        List<Long> nodeIds = repository.findNodeIdsByAcl(
                new NodePageRequest(currentAclId.getAsLong(), storeIds, lastNodeId, limit));
        if (nodeIds.size() < limit) {
            currentAclId = OptionalLong.empty();
        } else {
            lastNodeId = nodeIds.get(nodeIds.size() - 1);
        }
        return nodeIds;
    }

    private boolean selectCurrentAcl() {
        if (currentAclId.isEmpty()) {
            currentAclId = nextAclId();
            lastNodeId = NO_ID;
        }
        return currentAclId.isPresent();
    }

    private OptionalLong nextAclId() {
        while (pendingAclIds.isEmpty()) {
            if (!loadNextAclPage()) {
                return OptionalLong.empty();
            }
        }
        return OptionalLong.of(pendingAclIds.poll());
    }

    private boolean loadNextAclPage() {
        if (changeSetAclsExhausted && !advanceChangeSet()) {
            return false;
        }
        List<Long> aclIds = repository.findAclIdsByChangeSet(currentChangeSetId, lastAclId, pageSizes.acls());
        changeSetAclsExhausted = aclIds.size() < pageSizes.acls();
        if (!aclIds.isEmpty()) {
            lastAclId = aclIds.get(aclIds.size() - 1);
        }
        pendingAclIds.addAll(aclIds);
        return true;
    }

    private boolean advanceChangeSet() {
        Optional<AclChangeSetRef> changeSet = changeSets.next();
        if (changeSet.isEmpty()) {
            return false;
        }
        currentChangeSetId = changeSet.get().id();
        lastAclId = NO_ID;
        changeSetAclsExhausted = false;
        return true;
    }

    /**
     * Page sizes of the cursor.
     *
     * @param nodes node ids per page, positive
     * @param acls ACL ids per query, positive
     */
    public record CursorPageSizes(int nodes, int acls) {

        /**
         * @param nodes node ids per page
         * @param acls ACL ids per query
         * @throws IllegalArgumentException if a size is not positive
         */
        public CursorPageSizes {
            if (nodes <= 0 || acls <= 0) {
                throw new IllegalArgumentException("Page sizes must be positive, got nodes=" + nodes + ", acls=" + acls);
            }
        }
    }
}
