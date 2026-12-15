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
package fr.becpg.search.indexer.multiinstance;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What must change to go from the running instances to the registry: children to start, to restart and to stop.
 *
 * @param added entries without a child yet
 * @param changed entries whose fingerprint differs from the running child
 * @param removed ids of the children that are no longer in the registry (or disabled)
 */
public record InstanceRegistryDiff(List<InstanceDefinition> added, List<InstanceDefinition> changed, List<String> removed) {

    /**
     * Copies the lists so that the diff stays immutable.
     */
    public InstanceRegistryDiff {
        added = List.copyOf(added);
        changed = List.copyOf(changed);
        removed = List.copyOf(removed);
    }

    /**
     * Compares the running children with the registry.
     *
     * @param runningFingerprints fingerprint of each running child, by id
     * @param desired the registry entries
     * @return the diff
     */
    public static InstanceRegistryDiff between(Map<String, String> runningFingerprints, List<InstanceDefinition> desired) {
        List<InstanceDefinition> added = new ArrayList<>();
        List<InstanceDefinition> changed = new ArrayList<>();
        Set<String> desiredIds = new HashSet<>();
        for (InstanceDefinition definition : desired) {
            desiredIds.add(definition.id());
            String running = runningFingerprints.get(definition.id());
            if (running == null) {
                added.add(definition);
            } else if (!running.equals(definition.fingerprint())) {
                changed.add(definition);
            }
        }
        List<String> removed = new ArrayList<>();
        for (String id : runningFingerprints.keySet()) {
            if (!desiredIds.contains(id)) {
                removed.add(id);
            }
        }
        return new InstanceRegistryDiff(added, changed, removed);
    }

    /**
     * @return whether nothing has to change
     */
    public boolean isEmpty() {
        return added.isEmpty() && changed.isEmpty() && removed.isEmpty();
    }
}
