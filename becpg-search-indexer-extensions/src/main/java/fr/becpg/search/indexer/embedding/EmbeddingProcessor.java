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

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import fr.becpg.search.indexer.closure.EntityDocumentGateway;
import fr.becpg.search.indexer.closure.EntityMappingRegistrar;

/**
 * Computes and writes the vectors of one batch of entity documents.
 * <p>
 * The text fields and the stored fingerprint are read from the documents the upstream writers just indexed (one
 * {@code mget}, no database query); only the documents whose text changed since their vector was computed, or whose
 * vector comes from another model than the one becpg-ai last answered with, are sent to becpg-ai; the vectors are
 * L2-normalised and written with {@code doc} partial updates (no script), next to the model and the fingerprint.
 * Not thread-safe: the embedding worker is its only caller.
 */
public class EmbeddingProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(EmbeddingProcessor.class);
    private static final List<String> STATE_FIELDS = List.of(EmbeddingMappingBuilder.HASH_FIELD, EmbeddingMappingBuilder.MODEL_FIELD);
    /** Most texts per becpg-ai request ({@code ai.internal.embed.max-batch-size}). */
    static final int MAX_TEXTS_PER_REQUEST = 64;

    private final Parts parts;
    private final EntityTextSource textSource;
    private String lastModel;

    /**
     * @param parts the collaborators
     */
    public EmbeddingProcessor(Parts parts) {
        this.parts = parts;
        this.textSource = parts.textSource() != null ? parts.textSource()
                : new IndexTextSource(parts.gateway(), parts.textBuilder(), parts.enricher());
    }

    /**
     * The collaborators of the processor.
     *
     * @param gateway the search engine calls
     * @param registrar maps the vector fields once per concrete index
     * @param client the becpg-ai client
     * @param textBuilder builds the text of an entity from the index fields
     * @param dimension the dimension of the mapped vector field
     * @param enricher adds the labels of the associations and data lists, {@code null} for the text fields only
     * @param textSource gives the texts, {@code null} to read them from the index ({@code textBuilder} and {@code enricher})
     */
    public record Parts(EntityDocumentGateway gateway, EntityMappingRegistrar registrar, EmbeddingClient client,
            EmbeddingTextBuilder textBuilder, int dimension, EntityLabelEnricher enricher, EntityTextSource textSource) {

        /**
         * Parts reading the texts from the index fields, without label enrichment.
         *
         * @param gateway the search engine calls
         * @param registrar maps the vector fields once per concrete index
         * @param client the becpg-ai client
         * @param textBuilder builds the text of an entity
         * @param dimension the dimension of the mapped vector field
         */
        public Parts(EntityDocumentGateway gateway, EntityMappingRegistrar registrar, EmbeddingClient client,
                EmbeddingTextBuilder textBuilder, int dimension) {
            this(gateway, registrar, client, textBuilder, dimension, null, null);
        }
    }

    /**
     * Computes and writes the vectors of the documents whose texts changed: the whole text in {@code emb} and, when the
     * texts have aspects, one vector per aspect in the nested {@code emb_aspects}.
     *
     * @param index the index or alias name
     * @param documentIds the entity documents, at most one batch
     * @return the number of documents written
     * @throws IOException if the search engine, the repository or becpg-ai cannot be reached (the batch is retried)
     * @throws KnnUnavailableException if the index refused the mapping of the vector fields
     * @throws EmbeddingRejectedException if becpg-ai or the repository refused the batch or answered unusable vectors
     */
    public int process(String index, List<String> documentIds) throws IOException {
        if (!parts.registrar().ensureMapping(index)) {
            throw new KnnUnavailableException("Index " + index + " refused the mapping of the vector fields");
        }
        Map<String, Map<String, List<String>>> states = parts.gateway().readKeywordFields(index, documentIds, STATE_FIELDS);
        Map<String, EntityTexts> texts = textSource.texts(index, documentIds);
        List<PendingText> pending = selectPending(states, texts);
        Map<String, Map<String, Object>> documents = staleVectors(states, texts);
        if (pending.isEmpty() && documents.isEmpty()) {
            return 0;
        }
        List<String> flat = new ArrayList<>();
        for (PendingText text : pending) {
            flat.add(text.texts().whole());
            text.texts().aspects().forEach(aspect -> flat.add(aspect.text()));
        }
        documents.putAll(documentsOf(pending, embedAll(flat), lastModel));
        parts.gateway().partialUpdate(index, documents);
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Wrote the vectors of {} documents, {} texts, model {}", documents.size(), flat.size(), lastModel);
        }
        return documents.size();
    }

    /**
     * Clears the vectors of the documents that have some but no text any more: the repository gives no text to an entity
     * that holds too little besides its name (its generic vector floods the k-NN rankings), and a vector that outlives its
     * text keeps ranking an entity on what it no longer says.
     *
     * @param states the hash and model of the documents found, by id
     * @param texts the texts of the documents that have some
     * @return the vector fields to clear, by document id
     */
    Map<String, Map<String, Object>> staleVectors(Map<String, Map<String, List<String>>> states, Map<String, EntityTexts> texts) {
        Map<String, Map<String, Object>> cleared = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, List<String>>> state : states.entrySet()) {
            if (!texts.containsKey(state.getKey()) && (firstOf(state.getValue().get(EmbeddingMappingBuilder.HASH_FIELD)) != null)) {
                cleared.put(state.getKey(), clearedVectorFields());
            }
        }
        return cleared;
    }

    private static Map<String, Object> clearedVectorFields() {
        Map<String, Object> fields = new HashMap<>();
        for (String field : List.of(EmbeddingMappingBuilder.VECTOR_FIELD, EmbeddingMappingBuilder.ASPECTS_FIELD, EmbeddingMappingBuilder.MODEL_FIELD,
                EmbeddingMappingBuilder.HASH_FIELD)) {
            fields.put(field, null);
        }
        return fields;
    }

    /**
     * @param states the hash and model of the documents found, by id
     * @param texts the texts of the documents that have some
     * @return the documents that need new vectors
     */
    List<PendingText> selectPending(Map<String, Map<String, List<String>>> states, Map<String, EntityTexts> texts) {
        List<PendingText> pending = new ArrayList<>();
        for (Map.Entry<String, EntityTexts> text : texts.entrySet()) {
            Map<String, List<String>> state = states.get(text.getKey());
            if (state == null) {
                continue;
            }
            String hash = text.getValue().fingerprint();
            if (needsVector(state, hash)) {
                pending.add(new PendingText(text.getKey(), text.getValue(), hash));
            }
        }
        return pending;
    }

    private List<float[]> embedAll(List<String> texts) throws IOException {
        List<float[]> vectors = new ArrayList<>(texts.size());
        for (int from = 0; from < texts.size(); from += MAX_TEXTS_PER_REQUEST) {
            List<String> chunk = texts.subList(from, Math.min(texts.size(), from + MAX_TEXTS_PER_REQUEST));
            EmbeddingBatch batch = parts.client().embed(chunk);
            checkBatch(batch, chunk.size());
            if (lastModel != null && !lastModel.equals(batch.model()) && from > 0) {
                throw new IOException("becpg-ai changed its model within a batch, will be retried");
            }
            lastModel = batch.model();
            vectors.addAll(batch.vectors());
        }
        return vectors;
    }

    private boolean needsVector(Map<String, List<String>> values, String hash) {
        boolean sameText = hash.equals(firstOf(values.get(EmbeddingMappingBuilder.HASH_FIELD)));
        boolean sameModel = lastModel == null || lastModel.equals(firstOf(values.get(EmbeddingMappingBuilder.MODEL_FIELD)));
        return !sameText || !sameModel;
    }

    private void checkBatch(EmbeddingBatch batch, int expectedVectors) {
        if (batch.vectors().size() != expectedVectors) {
            throw new EmbeddingRejectedException("becpg-ai answered " + batch.vectors().size() + " vectors for " + expectedVectors + " texts");
        }
        for (float[] vector : batch.vectors()) {
            if (vector.length != parts.dimension()) {
                throw new EmbeddingRejectedException("becpg-ai answered vectors of dimension " + vector.length + " for a field of dimension "
                        + parts.dimension() + ": align ai.internal.embed.dimension and becpg.embedding.dimension");
            }
        }
    }

    private static Map<String, Map<String, Object>> documentsOf(List<PendingText> pending, List<float[]> vectors, String model) {
        Map<String, Map<String, Object>> documents = new LinkedHashMap<>();
        int next = 0;
        for (PendingText text : pending) {
            Optional<float[]> whole = VectorNormalizer.normalize(vectors.get(next++));
            List<Map<String, Object>> aspects = new ArrayList<>();
            for (EntityTexts.AspectText aspect : text.texts().aspects()) {
                Optional<float[]> unit = VectorNormalizer.normalize(vectors.get(next++));
                unit.ifPresent(vector -> aspects.add(Map.of(EmbeddingMappingBuilder.ASPECT_NAME_FIELD, aspect.name(),
                        EmbeddingMappingBuilder.ASPECT_VECTOR_FIELD, vector)));
            }
            if (whole.isPresent()) {
                Map<String, Object> fields = new HashMap<>();
                fields.put(EmbeddingMappingBuilder.VECTOR_FIELD, whole.get());
                fields.put(EmbeddingMappingBuilder.ASPECTS_FIELD, aspects);
                fields.put(EmbeddingMappingBuilder.MODEL_FIELD, model);
                fields.put(EmbeddingMappingBuilder.HASH_FIELD, text.hash());
                documents.put(text.documentId(), fields);
            }
        }
        return documents;
    }

    private static String firstOf(List<String> values) {
        return values == null || values.isEmpty() ? null : values.get(0);
    }

    /**
     * A document whose vectors must be computed.
     *
     * @param documentId the document id (node uuid)
     * @param texts its texts
     * @param hash their fingerprint
     */
    record PendingText(String documentId, EntityTexts texts, String hash) {
    }
}
