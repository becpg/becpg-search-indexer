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
package fr.becpg.search.indexer.embedding;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EmbeddingMappingBuilderTest {

    @Test
    void mapsAFaissHnswVectorOfTheConfiguredDimension() {
        EmbeddingProperties properties = new EmbeddingProperties();

        assertThat(EmbeddingMappingBuilder.build(properties)).containsOnlyKeys("emb", "emb_model", "emb_hash", "emb_aspects");
        assertThat(EmbeddingMappingBuilder.build(properties).get("emb").knnVector().dimension()).isEqualTo(768);
        assertThat(EmbeddingMappingBuilder.build(properties).get("emb").knnVector().method().engine()).isEqualTo("faiss");
    }

    @Test
    void scalarQuantisationIsLeftOutWithoutEncoder() {
        EmbeddingProperties properties = new EmbeddingProperties();
        assertThat(EmbeddingMappingBuilder.methodParameters(properties)).containsKey("encoder");

        properties.setEncoder("none");

        assertThat(EmbeddingMappingBuilder.methodParameters(properties)).containsOnlyKeys("m", "ef_construction");
    }
}
