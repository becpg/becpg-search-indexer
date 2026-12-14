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

import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Hands the state of one tracking run between {@link AclChangeTrackingService} and the step-scoped
 * reader: the change sets to skip on the way in, the change sets processed on the way out. Runs never
 * overlap (one scheduler thread), so one instance serves them all.
 */
public class AclTrackingRunContext {

    private volatile Set<Long> excludedChangeSetIds = Set.of();
    private final Queue<AclChangeSetRef> visitedChangeSets = new ConcurrentLinkedQueue<>();

    /**
     * Starts a run.
     *
     * @param excludedIds change sets already processed by previous runs
     */
    public void begin(Set<Long> excludedIds) {
        visitedChangeSets.clear();
        excludedChangeSetIds = Set.copyOf(excludedIds);
    }

    /**
     * @return change sets the current run must skip
     */
    public Set<Long> getExcludedChangeSetIds() {
        return excludedChangeSetIds;
    }

    /**
     * @param changeSet a change set handed to the current run
     */
    public void recordVisited(AclChangeSetRef changeSet) {
        visitedChangeSets.add(changeSet);
    }

    /**
     * @return change sets handed to the current run so far
     */
    public List<AclChangeSetRef> getVisitedChangeSets() {
        return List.copyOf(visitedChangeSets);
    }
}
