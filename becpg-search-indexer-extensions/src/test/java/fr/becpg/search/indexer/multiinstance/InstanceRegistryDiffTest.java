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

import static fr.becpg.search.indexer.multiinstance.InstanceTestDefinitions.definition;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class InstanceRegistryDiffTest {

    @Test
    void findsTheAddedChangedAndRemovedInstances() {
        InstanceDefinition kept = definition("kept");
        InstanceDefinition changed = definition("changed", "new-password", Map.of());
        InstanceDefinition added = definition("added");
        Map<String, String> running = Map.of("kept", kept.fingerprint(), "changed", definition("changed").fingerprint(),
                "removed", definition("removed").fingerprint());

        InstanceRegistryDiff diff = InstanceRegistryDiff.between(running, List.of(kept, changed, added));

        assertThat(diff.added()).containsExactly(added);
        assertThat(diff.changed()).containsExactly(changed);
        assertThat(diff.removed()).containsExactly("removed");
    }

    @Test
    void isEmptyWhenNothingChanged() {
        InstanceDefinition kept = definition("kept");

        assertThat(InstanceRegistryDiff.between(Map.of("kept", kept.fingerprint()), List.of(kept)).isEmpty()).isTrue();
    }
}
