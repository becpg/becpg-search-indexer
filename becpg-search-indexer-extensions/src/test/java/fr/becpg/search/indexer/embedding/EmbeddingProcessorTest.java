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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import fr.becpg.search.indexer.closure.EntityDocumentGateway;
import fr.becpg.search.indexer.closure.EntityMappingRegistrar;

class EmbeddingProcessorTest {

    private static final String INDEX = "alfresco";
    private static final String NAME = "cm%3Aname";

    private final EntityDocumentGateway gateway = mock(EntityDocumentGateway.class);
    private final EntityMappingRegistrar registrar = mock(EntityMappingRegistrar.class);
    private final List<List<String>> sentTexts = new ArrayList<>();
    private int answeredDimension = 2;
    private final EmbeddingClient client = texts -> {
        sentTexts.add(texts);
        List<float[]> vectors = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            vectors.add(answeredDimension == 2 ? new float[] { 3f, 4f } : new float[] { 1f });
        }
        return new EmbeddingBatch("model-1", answeredDimension, vectors);
    };
    private final EmbeddingProcessor processor = new EmbeddingProcessor(new EmbeddingProcessor.Parts(gateway, registrar, client,
            new EmbeddingTextBuilder(List.of("cm:name"), 100), 2));

    @BeforeEach
    void mappingAccepted() {
        when(registrar.ensureMapping(INDEX)).thenReturn(true);
    }

    @Test
    void sendsOnlyTheChangedTextsAndWritesNormalisedVectors() throws IOException {
        String unchangedHash = EmbeddingTextBuilder.fingerprint("name: Same");
        when(gateway.readKeywordFields(eq(INDEX), anyCollection(), anyCollection())).thenReturn(Map.of(
                "u1", Map.of(NAME, List.of("Pizza")),
                "u2", Map.of(NAME, List.of("Same"), "emb_hash", List.of(unchangedHash)),
                "u3", Map.of()));

        int written = processor.process(INDEX, List.of("u1", "u2", "u3"));

        assertThat(written).isEqualTo(1);
        assertThat(sentTexts).containsExactly(List.of("name: Pizza"));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Map<String, Object>>> documents = ArgumentCaptor.forClass(Map.class);
        verify(gateway).partialUpdate(eq(INDEX), documents.capture());
        Map<String, Object> fields = documents.getValue().get("u1");
        assertThat((float[]) fields.get("emb")).containsExactly(0.6f, 0.8f);
        assertThat(fields).containsEntry("emb_model", "model-1").containsEntry("emb_hash", EmbeddingTextBuilder.fingerprint("name: Pizza"));
    }

    @Test
    void nothingChangedMeansNoCallToBecpgAi() throws IOException {
        when(gateway.readKeywordFields(eq(INDEX), anyCollection(), anyCollection())).thenReturn(Map.of(
                "u2", Map.of(NAME, List.of("Same"), "emb_hash", List.of(EmbeddingTextBuilder.fingerprint("name: Same")))));

        assertThat(processor.process(INDEX, List.of("u2"))).isZero();
        assertThat(sentTexts).isEmpty();
        verify(gateway, never()).partialUpdate(any(), anyMap());
    }

    @Test
    void vectorsOfAnotherDimensionThanTheMappingAreRefused() throws IOException {
        answeredDimension = 1;
        when(gateway.readKeywordFields(eq(INDEX), anyCollection(), anyCollection())).thenReturn(Map.of("u1", Map.of(NAME, List.of("Pizza"))));

        assertThrows(EmbeddingRejectedException.class, () -> processor.process(INDEX, List.of("u1")));
        verify(gateway, never()).partialUpdate(any(), anyMap());
    }

    @Test
    void refusedMappingMeansKnnIsUnavailable() {
        when(registrar.ensureMapping(INDEX)).thenReturn(false);

        assertThrows(KnnUnavailableException.class, () -> processor.process(INDEX, List.of("u1")));
    }

    @Test
    void clearsTheVectorsOfADocumentThatLostItsTextWithoutCallingBecpgAi() throws IOException {
        EntityTextSource source = (index, ids) -> Map.of();
        EmbeddingProcessor repository = new EmbeddingProcessor(new EmbeddingProcessor.Parts(gateway, registrar, client,
                new EmbeddingTextBuilder(List.of("cm:name"), 100), 2, null, source));
        when(gateway.readKeywordFields(eq(INDEX), anyCollection(), anyCollection())).thenReturn(Map.of(
                "vectorised", Map.of("emb_hash", List.of("old-hash"), "emb_model", List.of("model-1")),
                "never-vectorised", Map.of()));

        assertThat(repository.process(INDEX, List.of("vectorised", "never-vectorised"))).isEqualTo(1);

        assertThat(sentTexts).isEmpty();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Map<String, Object>>> documents = ArgumentCaptor.forClass(Map.class);
        verify(gateway).partialUpdate(eq(INDEX), documents.capture());
        assertThat(documents.getValue()).containsOnlyKeys("vectorised");
        assertThat(documents.getValue().get("vectorised")).containsOnlyKeys("emb", "emb_aspects", "emb_model", "emb_hash").containsValue(null);
        assertThat(documents.getValue().get("vectorised").values()).containsOnlyNulls();
    }

    @Test
    void writesOneVectorPerAspectNextToTheWholeOne() throws IOException {
        EntityTextSource source = (index, ids) -> Map.of("u1", new EntityTexts("whole", List.of(
                new EntityTexts.AspectText("identity", "name"), new EntityTexts.AspectText("sensory", "creamy"))));
        EmbeddingProcessor aspects = new EmbeddingProcessor(new EmbeddingProcessor.Parts(gateway, registrar, client,
                new EmbeddingTextBuilder(List.of("cm:name"), 100), 2, null, source));
        when(gateway.readKeywordFields(eq(INDEX), anyCollection(), anyCollection())).thenReturn(Map.of("u1", Map.of()));

        assertThat(aspects.process(INDEX, List.of("u1"))).isEqualTo(1);

        assertThat(sentTexts).containsExactly(List.of("whole", "name", "creamy"));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Map<String, Object>>> documents = ArgumentCaptor.forClass(Map.class);
        verify(gateway).partialUpdate(eq(INDEX), documents.capture());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> written = (List<Map<String, Object>>) documents.getValue().get("u1").get("emb_aspects");
        assertThat(written).extracting(aspect -> aspect.get("aspect")).containsExactly("identity", "sensory");
        assertThat((float[]) written.get(1).get("emb")).containsExactly(0.6f, 0.8f);
    }

    @Test
    void splitsTheTextsIntoRequestsOfAtMostSixtyFourTexts() throws IOException {
        List<EntityTexts.AspectText> many = new java.util.ArrayList<>();
        for (int i = 0; i < 70; i++) {
            many.add(new EntityTexts.AspectText("a" + i, "t" + i));
        }
        EmbeddingProcessor aspects = new EmbeddingProcessor(new EmbeddingProcessor.Parts(gateway, registrar, client,
                new EmbeddingTextBuilder(List.of("cm:name"), 100), 2, null, (index, ids) -> Map.of("u1", new EntityTexts("w", many))));
        when(gateway.readKeywordFields(eq(INDEX), anyCollection(), anyCollection())).thenReturn(Map.of("u1", Map.of()));

        aspects.process(INDEX, List.of("u1"));

        assertThat(sentTexts).extracting(List::size).containsExactly(64, 7);
    }
}
