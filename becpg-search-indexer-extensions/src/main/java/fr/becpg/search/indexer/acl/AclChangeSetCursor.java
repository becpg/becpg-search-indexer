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
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Walks the change sets committed in a window, page by page, skipping the ones already processed by a
 * previous run. Not thread-safe: the reader that owns it serializes the calls.
 */
public class AclChangeSetCursor {

    private static final long NO_ID = 0L;

    private final AclChangeRepository repository;
    private final AclChangeWindow window;
    private final Set<Long> excludedIds;
    private final int pageSize;
    private final Consumer<AclChangeSetRef> visitor;
    private final Deque<AclChangeSetRef> pending = new ArrayDeque<>();
    private AclChangeSetRef keyset;
    private boolean exhausted;

    /**
     * @param repository ACL tables access
     * @param window commit-time window to walk
     * @param excludedIds change sets already processed, skipped
     * @param pageSize change sets per query, positive
     * @param visitor told about every change set handed out
     */
    public AclChangeSetCursor(AclChangeRepository repository, AclChangeWindow window, Set<Long> excludedIds, int pageSize,
            Consumer<AclChangeSetRef> visitor) {
        if (pageSize <= 0) {
            throw new IllegalArgumentException("Change set page size must be positive, got " + pageSize);
        }
        this.repository = repository;
        this.window = window;
        this.excludedIds = Set.copyOf(excludedIds);
        this.pageSize = pageSize;
        this.visitor = visitor;
        this.keyset = new AclChangeSetRef(NO_ID, window.fromEpochMs());
    }

    /**
     * @return the next change set to process, empty once the window is exhausted
     */
    public Optional<AclChangeSetRef> next() {
        while (pending.isEmpty()) {
            if (exhausted) {
                return Optional.empty();
            }
            loadPage();
        }
        AclChangeSetRef changeSet = pending.poll();
        visitor.accept(changeSet);
        return Optional.of(changeSet);
    }

    private void loadPage() {
        List<AclChangeSetRef> page = repository.findChangeSets(window, keyset, pageSize);
        exhausted = page.size() < pageSize;
        if (!page.isEmpty()) {
            keyset = page.get(page.size() - 1);
        }
        for (AclChangeSetRef changeSet : page) {
            if (!excludedIds.contains(changeSet.id())) {
                pending.add(changeSet);
            }
        }
    }
}
