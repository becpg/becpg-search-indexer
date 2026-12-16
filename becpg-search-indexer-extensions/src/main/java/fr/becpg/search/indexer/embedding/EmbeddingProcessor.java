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

    private final Parts parts;
    private final List<String> readFields;
    private String lastModel;

    /**
     * @param parts the collaborators
     */
    public EmbeddingProcessor(Parts parts) {
        this.parts = parts;
        List<String> fields = new ArrayList<>(parts.textBuilder().indexFields());
        fields.add(EmbeddingMappingBuilder.HASH_FIELD);
        fields.add(EmbeddingMappingBuilder.MODEL_FIELD);
        this.readFields = List.copyOf(fields);
    }

    /**
     * The collaborators of the processor.
     *
     * @param gateway the search engine calls
     * @param registrar maps the vector fields once per concrete index
     * @param client the becpg-ai client
     * @param textBuilder builds the text of an entity
     * @param dimension the dimension of the mapped vector field
     * @param enricher adds the labels of the associations and data lists, {@code null} for the text fields only
     */
    public record Parts(EntityDocumentGateway gateway, EntityMappingRegistrar registrar, EmbeddingClient client,
            EmbeddingTextBuilder textBuilder, int dimension, EntityLabelEnricher enricher) {

        /**
         * Parts without label enrichment.
         *
         * @param gateway the search engine calls
         * @param registrar maps the vector fields once per concrete index
         * @param client the becpg-ai client
         * @param textBuilder builds the text of an entity
         * @param dimension the dimension of the mapped vector field
         */
        public Parts(EntityDocumentGateway gateway, EntityMappingRegistrar registrar, EmbeddingClient client,
                EmbeddingTextBuilder textBuilder, int dimension) {
            this(gateway, registrar, client, textBuilder, dimension, null);
        }
    }

    /**
     * Computes and writes the vectors of the documents whose text changed.
     *
     * @param index the index or alias name
     * @param documentIds the entity documents, at most one becpg-ai batch
     * @return the number of vectors written
     * @throws IOException if the search engine or becpg-ai cannot be reached (the batch is retried)
     * @throws KnnUnavailableException if the index refused the vector mapping
     * @throws EmbeddingRejectedException if becpg-ai refused the batch or answered unusable vectors
     */
    public int process(String index, List<String> documentIds) throws IOException {
        if (!parts.registrar().ensureMapping(index)) {
            throw new KnnUnavailableException("Index " + index + " refused the mapping of the vector fields");
        }
        Map<String, Map<String, List<String>>> sources = parts.gateway().readKeywordFields(index, documentIds, readFields);
        Map<String, String> labels = parts.enricher() == null ? Map.of() : parts.enricher().enrich(index, sources.keySet());
        List<PendingText> pending = selectPending(sources, labels);
        if (pending.isEmpty()) {
            return 0;
        }
        EmbeddingBatch batch = parts.client().embed(textsOf(pending));
        checkBatch(batch, pending.size());
        lastModel = batch.model();
        Map<String, Map<String, Object>> documents = documentsOf(pending, batch);
        parts.gateway().partialUpdate(index, documents);
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Wrote {} vectors of model {} ({} documents read)", documents.size(), batch.model(), documentIds.size());
        }
        return documents.size();
    }

    /**
     * @param sources the values read, by document found
     * @param labels the label lines of the documents that have some
     * @return the documents that need a new vector, with their text and fingerprint
     */
    List<PendingText> selectPending(Map<String, Map<String, List<String>>> sources, Map<String, String> labels) {
        List<PendingText> pending = new ArrayList<>();
        for (Map.Entry<String, Map<String, List<String>>> source : sources.entrySet()) {
            String text = parts.textBuilder().buildText(source.getValue(), labels.get(source.getKey()));
            if (text.isEmpty()) {
                continue;
            }
            String hash = EmbeddingTextBuilder.fingerprint(text);
            if (needsVector(source.getValue(), hash)) {
                pending.add(new PendingText(source.getKey(), text, hash));
            }
        }
        return pending;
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

    private static Map<String, Map<String, Object>> documentsOf(List<PendingText> pending, EmbeddingBatch batch) {
        Map<String, Map<String, Object>> documents = new LinkedHashMap<>();
        for (int i = 0; i < pending.size(); i++) {
            PendingText text = pending.get(i);
            Optional<float[]> unit = VectorNormalizer.normalize(batch.vectors().get(i));
            if (unit.isPresent()) {
                Map<String, Object> fields = new HashMap<>();
                fields.put(EmbeddingMappingBuilder.VECTOR_FIELD, unit.get());
                fields.put(EmbeddingMappingBuilder.MODEL_FIELD, batch.model());
                fields.put(EmbeddingMappingBuilder.HASH_FIELD, text.hash());
                documents.put(text.documentId(), fields);
            }
        }
        return documents;
    }

    private static List<String> textsOf(List<PendingText> pending) {
        List<String> texts = new ArrayList<>(pending.size());
        for (PendingText text : pending) {
            texts.add(text.text());
        }
        return texts;
    }

    private static String firstOf(List<String> values) {
        return values == null || values.isEmpty() ? null : values.get(0);
    }

    /**
     * A document whose vector must be computed.
     *
     * @param documentId the document id (node uuid)
     * @param text the consolidated text
     * @param hash its fingerprint
     */
    record PendingText(String documentId, String text, String hash) {
    }
}
