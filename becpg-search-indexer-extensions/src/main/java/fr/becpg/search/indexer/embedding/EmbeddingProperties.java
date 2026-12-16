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

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the entity vectors ({@code becpg.embedding.*}), off by default: without {@code becpg.embedding.enabled=true}
 * no bean of the package exists, nothing is mapped and becpg-ai is never called.
 */
@ConfigurationProperties(prefix = EmbeddingProperties.PREFIX)
public class EmbeddingProperties {

    /** Property prefix of the embedding settings. */
    public static final String PREFIX = "becpg.embedding";

    /** Texts per aspect built by the repository from its AI channel. */
    public static final String TEXT_SOURCE_REPOSITORY = "repository";

    /** Texts read from the index fields ({@code text-fields}, {@code label-sources}), one vector per entity. */
    public static final String TEXT_SOURCE_INDEX = "index";

    private static final int DEFAULT_DIMENSION = 768;
    private static final int DEFAULT_BATCH_SIZE = 32;
    private static final int DEFAULT_QUEUE_CAPACITY = 20_000;
    private static final long DEFAULT_OFFER_TIMEOUT_MS = 0;
    private static final long DEFAULT_POLL_INTERVAL_MS = 1_000;
    private static final long DEFAULT_REQUEST_TIMEOUT_MS = 30_000;
    private static final int DEFAULT_MAX_ATTEMPTS = 5;
    private static final long DEFAULT_INITIAL_BACKOFF_MS = 1_000;
    private static final long DEFAULT_MAX_BACKOFF_MS = 60_000;
    private static final int DEFAULT_MAX_TEXT_LENGTH = 4_000;
    private static final int DEFAULT_HNSW_M = 16;
    private static final int DEFAULT_HNSW_EF_CONSTRUCTION = 128;
    private static final String DEFAULT_ENCODER = "fp16";
    private static final long DEFAULT_IDENTITY_CHECK_INTERVAL_MS = 60_000;
    private static final int DEFAULT_LABEL_MAX_VALUES = 15;
    private static final int DEFAULT_LABEL_MAX_DESCRIPTION_LENGTH = 160;

    private boolean enabled;
    private String aiUrl = "";
    private String aiToken = "";
    private int dimension = DEFAULT_DIMENSION;
    private List<String> entityTypes = new ArrayList<>(List.of("bcpg:finishedProduct", "bcpg:semiFinishedProduct",
            "bcpg:localSemiFinishedProduct", "bcpg:rawMaterial", "bcpg:packagingMaterial", "bcpg:packagingKit",
            "bcpg:resourceProduct", "bcpg:supplier", "bcpg:client", "bcpg:productSpecification"));
    private List<String> textFields = new ArrayList<>(List.of("cm:name", "cm:title", "bcpg:legalName",
            "bcpg:pluralLegalName", "bcpg:code", "bcpg:erpCode", "cm:description", "bcpg:productComments"));
    private List<String> labelSources = new ArrayList<>(List.of("bcpg:productHierarchy1/label=family",
            "bcpg:productHierarchy2/label=subfamily", "bcpg:suppliers/label=suppliers", "bcpg:geoOrigin/label=origin",
            "dl_ingList/bcpg:ingListIng/label=ingredients/sort=bcpg:ingListQtyPerc",
            "dl_labelClaimList/bcpg:lclLabelClaim/label=claims/when=bcpg:lclClaimValue=true"));
    private List<String> labelFields = new ArrayList<>(List.of("bcpg:legalName", "bcpg:charactName", "bcpg:lkvValue",
            "bcpg:lvValue", "cm:title", "cm:name"));
    private String labelQualifierField = "bcpg:ingTypeV2";
    private String labelDescriptionField = "cm:description";
    private int labelMaxValues = DEFAULT_LABEL_MAX_VALUES;
    private int labelMaxDescriptionLength = DEFAULT_LABEL_MAX_DESCRIPTION_LENGTH;
    private String textSource = TEXT_SOURCE_REPOSITORY;
    private int batchSize = DEFAULT_BATCH_SIZE;
    private int queueCapacity = DEFAULT_QUEUE_CAPACITY;
    private long offerTimeoutMs = DEFAULT_OFFER_TIMEOUT_MS;
    private long pollIntervalMs = DEFAULT_POLL_INTERVAL_MS;
    private long requestTimeoutMs = DEFAULT_REQUEST_TIMEOUT_MS;
    private int maxAttempts = DEFAULT_MAX_ATTEMPTS;
    private long initialBackoffMs = DEFAULT_INITIAL_BACKOFF_MS;
    private long maxBackoffMs = DEFAULT_MAX_BACKOFF_MS;
    private int maxTextLength = DEFAULT_MAX_TEXT_LENGTH;
    private String encoder = DEFAULT_ENCODER;
    private int hnswM = DEFAULT_HNSW_M;
    private int hnswEfConstruction = DEFAULT_HNSW_EF_CONSTRUCTION;
    private long identityCheckIntervalMs = DEFAULT_IDENTITY_CHECK_INTERVAL_MS;

    /**
     * @return whether the entity vectors are computed and written
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * @param enabled whether the entity vectors are computed and written
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * @return the becpg-ai base URL, {@code POST <aiUrl>/internal/ai/embed} is called
     */
    public String getAiUrl() {
        return aiUrl;
    }

    /**
     * @param aiUrl the becpg-ai base URL
     */
    public void setAiUrl(String aiUrl) {
        this.aiUrl = aiUrl;
    }

    /**
     * @return the service token of becpg-ai ({@code ai.internal.auth.token}), sent as the {@code Authorization} header
     */
    public String getAiToken() {
        return aiToken;
    }

    /**
     * @param aiToken the service token of becpg-ai
     */
    public void setAiToken(String aiToken) {
        this.aiToken = aiToken;
    }

    /**
     * @return the vector dimension, the same as {@code ai.internal.embed.dimension} on becpg-ai
     */
    public int getDimension() {
        return dimension;
    }

    /**
     * @param dimension the vector dimension
     */
    public void setDimension(int dimension) {
        this.dimension = dimension;
    }

    /**
     * @return the types whose documents get a vector, as {@code prefix:localName}
     */
    public List<String> getEntityTypes() {
        return entityTypes;
    }

    /**
     * @param entityTypes the types whose documents get a vector
     */
    public void setEntityTypes(List<String> entityTypes) {
        this.entityTypes = entityTypes;
    }

    /**
     * @return the properties whose values make the vectorised text, in that order, as {@code prefix:localName}
     */
    public List<String> getTextFields() {
        return textFields;
    }

    /**
     * @param textFields the properties whose values make the vectorised text
     */
    public void setTextFields(List<String> textFields) {
        this.textFields = textFields;
    }

    /**
     * @return the associations and data list associations whose target labels are added to the text, see {@link LabelSource};
     *         empty to vectorise the text fields only
     */
    public List<String> getLabelSources() {
        return labelSources;
    }

    /**
     * @param labelSources the label sources
     */
    public void setLabelSources(List<String> labelSources) {
        this.labelSources = labelSources;
    }

    /**
     * @return the properties of a target holding its label, the first one with a value wins
     */
    public List<String> getLabelFields() {
        return labelFields;
    }

    /**
     * @param labelFields the label properties of a target
     */
    public void setLabelFields(List<String> labelFields) {
        this.labelFields = labelFields;
    }

    /**
     * @return the association of a target whose label qualifies it (the function of an ingredient), empty for none
     */
    public String getLabelQualifierField() {
        return labelQualifierField;
    }

    /**
     * @param labelQualifierField the qualifier association of a target
     */
    public void setLabelQualifierField(String labelQualifierField) {
        this.labelQualifierField = labelQualifierField;
    }

    /**
     * @return the property describing a target, added after its label, empty for none
     */
    public String getLabelDescriptionField() {
        return labelDescriptionField;
    }

    /**
     * @param labelDescriptionField the description property of a target
     */
    public void setLabelDescriptionField(String labelDescriptionField) {
        this.labelDescriptionField = labelDescriptionField;
    }

    /**
     * @return the maximum number of labels per line
     */
    public int getLabelMaxValues() {
        return labelMaxValues;
    }

    /**
     * @param labelMaxValues the maximum number of labels per line
     */
    public void setLabelMaxValues(int labelMaxValues) {
        this.labelMaxValues = labelMaxValues;
    }

    /**
     * @return the maximum number of characters of a target description
     */
    public int getLabelMaxDescriptionLength() {
        return labelMaxDescriptionLength;
    }

    /**
     * @param labelMaxDescriptionLength the maximum number of characters of a target description
     */
    public void setLabelMaxDescriptionLength(int labelMaxDescriptionLength) {
        this.labelMaxDescriptionLength = labelMaxDescriptionLength;
    }

    /**
     * @return the maximum number of texts sent to becpg-ai in one request
     */
    public int getBatchSize() {
        return batchSize;
    }

    /**
     * @param batchSize the maximum number of texts sent to becpg-ai in one request
     */
    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    /**
     * @return the maximum number of entities waiting for their vector
     */
    public int getQueueCapacity() {
        return queueCapacity;
    }

    /**
     * @param queueCapacity the maximum number of entities waiting for their vector
     */
    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }

    /**
     * @return how long the indexing waits for room in a full queue before leaving the entity out, 0 to never wait
     */
    public long getOfferTimeoutMs() {
        return offerTimeoutMs;
    }

    /**
     * @param offerTimeoutMs how long the indexing waits for room in a full queue
     */
    public void setOfferTimeoutMs(long offerTimeoutMs) {
        this.offerTimeoutMs = offerTimeoutMs;
    }

    /**
     * @return how long the worker waits for entities before checking again whether it must stop
     */
    public long getPollIntervalMs() {
        return pollIntervalMs;
    }

    /**
     * @param pollIntervalMs how long the worker waits for entities
     */
    public void setPollIntervalMs(long pollIntervalMs) {
        this.pollIntervalMs = pollIntervalMs;
    }

    /**
     * @return the timeout of one becpg-ai request
     */
    public long getRequestTimeoutMs() {
        return requestTimeoutMs;
    }

    /**
     * @param requestTimeoutMs the timeout of one becpg-ai request
     */
    public void setRequestTimeoutMs(long requestTimeoutMs) {
        this.requestTimeoutMs = requestTimeoutMs;
    }

    /**
     * @return the attempts of a batch before its entities are left without a new vector
     */
    public int getMaxAttempts() {
        return maxAttempts;
    }

    /**
     * @param maxAttempts the attempts of a batch
     */
    public void setMaxAttempts(int maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    /**
     * @return the pause after the first failed attempt, doubled after each further one
     */
    public long getInitialBackoffMs() {
        return initialBackoffMs;
    }

    /**
     * @param initialBackoffMs the pause after the first failed attempt
     */
    public void setInitialBackoffMs(long initialBackoffMs) {
        this.initialBackoffMs = initialBackoffMs;
    }

    /**
     * @return the longest pause between two attempts
     */
    public long getMaxBackoffMs() {
        return maxBackoffMs;
    }

    /**
     * @param maxBackoffMs the longest pause between two attempts
     */
    public void setMaxBackoffMs(long maxBackoffMs) {
        this.maxBackoffMs = maxBackoffMs;
    }

    /**
     * @return the maximum number of characters of a vectorised text, under {@code ai.internal.embed.max-text-length}
     */
    public int getMaxTextLength() {
        return maxTextLength;
    }

    /**
     * @param maxTextLength the maximum number of characters of a vectorised text
     */
    public void setMaxTextLength(int maxTextLength) {
        this.maxTextLength = maxTextLength;
    }

    /**
     * @return the Faiss scalar quantisation of the stored vectors: {@code fp16} (half the memory) or {@code none}
     */
    public String getEncoder() {
        return encoder;
    }

    /**
     * @param encoder the Faiss scalar quantisation: {@code fp16} or {@code none}
     */
    public void setEncoder(String encoder) {
        this.encoder = encoder;
    }

    /**
     * @return the HNSW {@code m} parameter (links per node)
     */
    public int getHnswM() {
        return hnswM;
    }

    /**
     * @param hnswM the HNSW {@code m} parameter
     */
    public void setHnswM(int hnswM) {
        this.hnswM = hnswM;
    }

    /**
     * @return the HNSW {@code ef_construction} parameter
     */
    public int getHnswEfConstruction() {
        return hnswEfConstruction;
    }

    /**
     * @param hnswEfConstruction the HNSW {@code ef_construction} parameter
     */
    public void setHnswEfConstruction(int hnswEfConstruction) {
        this.hnswEfConstruction = hnswEfConstruction;
    }

    /**
     * @return the delay between two checks that the index behind the name was not recreated, in milliseconds
     */
    public long getIdentityCheckIntervalMs() {
        return identityCheckIntervalMs;
    }

    /**
     * @param identityCheckIntervalMs the delay between two checks that the index behind the name was not recreated
     */
    public void setIdentityCheckIntervalMs(long identityCheckIntervalMs) {
        this.identityCheckIntervalMs = identityCheckIntervalMs;
    }

    /**
     * @return where the texts come from: {@code repository} (one text per aspect of the AI channel, the default; needs
     *         {@code alfresco.repository.url}) or {@code index} (the text fields and labels of the indexed document)
     */
    public String getTextSource() {
        return textSource;
    }

    /**
     * @param textSource where the texts come from
     */
    public void setTextSource(String textSource) {
        this.textSource = textSource;
    }
}
