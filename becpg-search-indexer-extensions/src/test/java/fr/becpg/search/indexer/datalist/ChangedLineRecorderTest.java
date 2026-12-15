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
package fr.becpg.search.indexer.datalist;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import org.alfresco.database.connector.PrefixUriMapper;
import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.database.connector.model.QName;

class ChangedLineRecorderTest {

    private static final String BECPG_URI = "http://www.bcpg.fr/model/becpg/1.0";

    private final PrefixUriMapper prefixes = uri -> BECPG_URI.equals(uri) ? "bcpg" : null;
    private final ChangedLineRecorder recorder = new ChangedLineRecorder(List.of("bcpg:nutList"), () -> prefixes);

    @Test
    void recordsOnlyTheLinesOfTheConfiguredTypes() {
        recorder.record(node(1L, BECPG_URI, "nutList"));
        recorder.record(node(2L, BECPG_URI, "finishedProduct"));
        recorder.record(node(3L, "http://other", "nutList"));

        assertThat(recorder.drain()).containsExactly(1L);
    }

    @Test
    void drainReturnsEachLineOnce() {
        recorder.record(node(1L, BECPG_URI, "nutList"));

        assertThat(recorder.drain()).containsExactly(1L);
        assertThat(recorder.drain()).isEmpty();
    }

    @Test
    void restoredLinesAreDrainedAgain() {
        recorder.restore(Set.of(4L));

        assertThat(recorder.drain()).containsExactly(4L);
    }

    @Test
    void ignoresANodeWithoutTypeOrId() {
        recorder.record(new AlfrescoNode());
        recorder.record(null);

        assertThat(recorder.drain()).isEmpty();
    }

    @Test
    void recordsTheUuidOfAPurgedNodeWhateverItsType() {
        AlfrescoNode purged = node(5L, "http://www.alfresco.org/model/system/1.0", "deleted");
        purged.setNodeRef("workspace://SpacesStore/l5");

        recorder.record(purged);

        assertThat(recorder.drainRemoved()).containsExactly("l5");
        assertThat(recorder.drain()).isEmpty();
    }

    @Test
    void anArchivedLineIsARemovedNodeNotAChangedLine() {
        AlfrescoNode archived = node(6L, BECPG_URI, "nutList");
        archived.setProtocol("archive");
        archived.setNodeRef("archive://SpacesStore/l6");

        recorder.record(archived);

        assertThat(recorder.drainRemoved()).containsExactly("l6");
        assertThat(recorder.drain()).isEmpty();
    }

    @Test
    void restoredRemovedNodesAreDrainedAgainOnce() {
        recorder.restoreRemoved(Set.of("l7"));

        assertThat(recorder.drainRemoved()).containsExactly("l7");
        assertThat(recorder.drainRemoved()).isEmpty();
    }

    @Test
    void aRemovedNodeWithoutReferenceIsIgnored() {
        AlfrescoNode archived = node(8L, BECPG_URI, "finishedProduct");
        archived.setProtocol("archive");

        recorder.record(archived);

        assertThat(recorder.drainRemoved()).isEmpty();
    }

    static AlfrescoNode node(long id, String uri, String localName) {
        QName type = new QName();
        type.setUri(uri);
        type.setLocalName(localName);
        AlfrescoNode node = new AlfrescoNode();
        node.setId(id);
        node.setType(type);
        return node;
    }
}
