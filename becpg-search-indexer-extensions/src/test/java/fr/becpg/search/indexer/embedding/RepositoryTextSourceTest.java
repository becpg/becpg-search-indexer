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
package fr.becpg.search.indexer.embedding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class RepositoryTextSourceTest {

    @Test
    void asksTheEntitiesByNodeRef() {
        assertThat(RepositoryTextSource.requestBody(List.of("u1", "u2")))
                .isEqualTo("{\"nodeRefs\":[\"workspace://SpacesStore/u1\",\"workspace://SpacesStore/u2\"]}");
    }

    @Test
    void readsTheAspectsAndJoinsThemIntoTheWholeTextWithinItsLength() throws Exception {
        Map<String, EntityTexts> texts = RepositoryTextSource.parse("""
                {"configVersion": "v1", "items": [
                  {"nodeRef": "workspace://SpacesStore/u1", "aspects": [
                    {"name": "identity", "text": "Name: Crème vanille"}, {"name": "sensory", "text": "Sensory: Texture, onctueuse"},
                    {"name": "claims", "text": " "}]},
                  {"nodeRef": "workspace://SpacesStore/u2", "aspects": []}]}""", 30);

        assertThat(texts).containsOnlyKeys("u1");
        assertThat(texts.get("u1").aspects()).containsExactly(new EntityTexts.AspectText("identity", "Name: Crème vanille"),
                new EntityTexts.AspectText("sensory", "Sensory: Texture, onctueuse"));
        assertThat(texts.get("u1").whole()).isEqualTo("Name: Crème vanille\nSensory: T");
    }

    @Test
    void aChangedAspectChangesTheFingerprint() {
        EntityTexts one = new EntityTexts("w", List.of(new EntityTexts.AspectText("sensory", "a")));
        EntityTexts two = new EntityTexts("w", List.of(new EntityTexts.AspectText("sensory", "b")));

        assertThat(one.fingerprint()).isNotEqualTo(two.fingerprint());
        assertThat(new EntityTexts("w", List.of()).fingerprint()).isEqualTo(EmbeddingTextBuilder.fingerprint("w"));
    }
}
