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
package fr.becpg.search.indexer.admin;

import java.util.Optional;

import fr.becpg.search.indexer.acl.AclChangeTrackingService;
import fr.becpg.search.indexer.acl.AclTrackingStatus;

/**
 * What the admin API needs from the ACL change tracker, which runs next to the upstream scheduler with its own watermark ({@code alf_acl_change_set}): the await API must not answer before permission changes are indexed, and the status must show a stalled tracker.
 */
public interface AclTrackerView {

    /** View of an indexer without ACL tracker: never waits, reports nothing. */
    AclTrackerView NONE = new AclTrackerView() {

        @Override
        public boolean isCaughtUpTo(long epochMs) {
            return true;
        }

        @Override
        public Optional<AclTrackingStatus> status() {
            return Optional.empty();
        }

        @Override
        public void requestCycle() {
            // No tracker, nothing to wake up
        }
    };

    /**
     * @param epochMs a repository commit time
     * @return whether the ACL changes committed before that time are indexed, {@code true} when the tracker does not run
     */
    boolean isCaughtUpTo(long epochMs);

    /**
     * @return the tracker status, empty when there is no tracker
     */
    Optional<AclTrackingStatus> status();

    /**
     * Asks the tracker for a cycle now rather than at its next polling, so that a pending await is answered quickly.
     */
    void requestCycle();

    /**
     * @param tracker the ACL change tracker, or {@code null} when it is disabled
     * @return the view of that tracker
     */
    static AclTrackerView of(AclChangeTrackingService tracker) {
        if (tracker == null) {
            return NONE;
        }
        return new AclTrackerView() {

            @Override
            public boolean isCaughtUpTo(long epochMs) {
                return !tracker.isRunning() || tracker.isCaughtUpTo(epochMs);
            }

            @Override
            public Optional<AclTrackingStatus> status() {
                return Optional.of(tracker.getStatus());
            }

            @Override
            public void requestCycle() {
                tracker.requestCycle();
            }
        };
    }
}
