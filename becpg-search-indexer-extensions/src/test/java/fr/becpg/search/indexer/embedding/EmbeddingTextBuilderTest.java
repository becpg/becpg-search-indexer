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

class EmbeddingTextBuilderTest {

    private final EmbeddingTextBuilder builder = new EmbeddingTextBuilder(List.of("cm:name", "bcpg:code", "cm:description"), 1000);

    @Test
    void buildsOneLabelledLinePerFilledFieldInTheConfiguredOrder() {
        String text = builder.buildText(Map.of("cm%3Adescription", List.of("Tomato pizza"), "cm%3Aname", List.of("Pizza"),
                "bcpg%3Acode", List.of(" ")));

        assertThat(text).isEqualTo("name: Pizza\ndescription: Tomato pizza");
    }

    @Test
    void cutsTheTextAtTheMaximumLength() {
        EmbeddingTextBuilder shortBuilder = new EmbeddingTextBuilder(List.of("cm:name"), 8);

        assertThat(shortBuilder.buildText(Map.of("cm%3Aname", List.of("Margherita")))).isEqualTo("name: Ma");
    }

    @Test
    void fingerprintChangesWithTheText() {
        assertThat(EmbeddingTextBuilder.fingerprint("a")).hasSize(64).isEqualTo(EmbeddingTextBuilder.fingerprint("a"))
                .isNotEqualTo(EmbeddingTextBuilder.fingerprint("b"));
    }

    @Test
    void readsTheEncodedIndexFields() {
        assertThat(builder.indexFields()).containsExactly("cm%3Aname", "bcpg%3Acode", "cm%3Adescription");
    }
}
