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

import java.util.LinkedHashMap;
import java.util.Map;

import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch._types.mapping.Property;

/**
 * Builds the mapping of the vector fields of the entity documents.
 * <p>
 * {@value #VECTOR_FIELD} is a {@code knn_vector} indexed by Faiss HNSW with the {@code innerproduct} space: the vectors are
 * L2-normalised on both sides (indexer and repository), so the inner product is the cosine similarity, the space every
 * Faiss version of OpenSearch 2.x supports. With the {@code fp16} encoder, Faiss keeps each component on 16 bits (scalar
 * quantisation, OpenSearch 2.13+), half the memory of the default 32-bit floats for a recall loss below one point on text
 * embeddings; OpenSearch 2.19 has no int8 quantisation for Faiss (only for the Lucene engine), so fp16 is the default.
 */
public final class EmbeddingMappingBuilder {

    /** The vector of the entity. */
    public static final String VECTOR_FIELD = "emb";
    /** The model (and version) that computed the vector. */
    public static final String MODEL_FIELD = "emb_model";
    /** The SHA-256 fingerprint of the vectorised text. */
    public static final String HASH_FIELD = "emb_hash";
    /** Nested field holding one vector per aspect. */
    public static final String ASPECTS_FIELD = "emb_aspects";
    /** Aspect name, in {@link #ASPECTS_FIELD}. */
    public static final String ASPECT_NAME_FIELD = "aspect";
    /** Aspect vector, in {@link #ASPECTS_FIELD}. */
    public static final String ASPECT_VECTOR_FIELD = "emb";

    static final String ENCODER_NONE = "none";

    private static final String METHOD_HNSW = "hnsw";
    private static final String ENGINE_FAISS = "faiss";
    private static final String SPACE_INNER_PRODUCT = "innerproduct";
    private static final String PARAM_M = "m";
    private static final String PARAM_EF_CONSTRUCTION = "ef_construction";
    private static final String PARAM_ENCODER = "encoder";
    private static final String ENCODER_NAME = "name";
    private static final String ENCODER_PARAMETERS = "parameters";
    private static final String ENCODER_SCALAR_QUANTISATION = "sq";
    private static final String ENCODER_TYPE = "type";

    private EmbeddingMappingBuilder() {
    }

    /**
     * @param properties the embedding settings
     * @return the vector, model and fingerprint fields, by name
     */
    public static Map<String, Property> build(EmbeddingProperties properties) {
        Map<String, Property> fields = new LinkedHashMap<>();
        fields.put(VECTOR_FIELD, vectorProperty(properties));
        fields.put(MODEL_FIELD, Property.of(p -> p.keyword(k -> k)));
        fields.put(HASH_FIELD, Property.of(p -> p.keyword(k -> k.index(false))));
        Property vector = vectorProperty(properties);
        fields.put(ASPECTS_FIELD, Property.of(p -> p.nested(n -> n.properties(ASPECT_NAME_FIELD, Property.of(a -> a.keyword(k -> k)))
                .properties(ASPECT_VECTOR_FIELD, vector))));
        return fields;
    }

    /**
     * @param properties the embedding settings
     * @return the HNSW parameters, with the scalar quantisation unless the encoder is {@value #ENCODER_NONE}
     */
    static Map<String, JsonData> methodParameters(EmbeddingProperties properties) {
        Map<String, JsonData> parameters = new LinkedHashMap<>();
        parameters.put(PARAM_M, JsonData.of(properties.getHnswM()));
        parameters.put(PARAM_EF_CONSTRUCTION, JsonData.of(properties.getHnswEfConstruction()));
        String encoder = properties.getEncoder();
        if (encoder != null && !encoder.isBlank() && !ENCODER_NONE.equalsIgnoreCase(encoder)) {
            parameters.put(PARAM_ENCODER, JsonData.of(Map.of(ENCODER_NAME, ENCODER_SCALAR_QUANTISATION, ENCODER_PARAMETERS,
                    Map.of(ENCODER_TYPE, encoder))));
        }
        return parameters;
    }

    private static Property vectorProperty(EmbeddingProperties properties) {
        Map<String, JsonData> parameters = methodParameters(properties);
        return Property.of(p -> p.knnVector(k -> k.dimension(properties.getDimension())
                .method(m -> m.name(METHOD_HNSW).engine(ENGINE_FAISS).spaceType(SPACE_INNER_PRODUCT).parameters(parameters))));
    }
}
