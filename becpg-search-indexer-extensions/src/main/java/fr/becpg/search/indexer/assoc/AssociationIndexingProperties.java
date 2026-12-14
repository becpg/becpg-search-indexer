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
package fr.becpg.search.indexer.assoc;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the peer association indexing ({@code becpg.assoc.*}).
 * <p>
 * Every peer association of an indexed node (a row of {@code alf_node_assoc}) becomes a multi-valued keyword field named like a property, so that AFTS can query {@code @bcpg:suppliers:"workspace://SpacesStore/<uuid>"}.
 */
@ConfigurationProperties(prefix = AssociationIndexingProperties.PREFIX)
public class AssociationIndexingProperties {

    /** Property prefix of the association indexing settings. */
    public static final String PREFIX = "becpg.assoc";

    /** Name of the switch property, relative to {@link #PREFIX}. */
    public static final String ENABLED = "enabled";

    private static final String DEFAULT_TARGET_STORE = "workspace://SpacesStore";
    private static final int DEFAULT_QUERY_BATCH_SIZE = 500;
    private static final int DEFAULT_TOTAL_FIELDS_HEADROOM = 100;

    private boolean enabled = true;
    private String targetStore = DEFAULT_TARGET_STORE;
    private AssociationValueFormat valueFormat = AssociationValueFormat.NODEREF;
    private int queryBatchSize = DEFAULT_QUERY_BATCH_SIZE;
    private long totalFieldsLimit;
    private int totalFieldsHeadroom = DEFAULT_TOTAL_FIELDS_HEADROOM;
    private boolean clearStaleFields = true;
    private long identityCheckIntervalMs = AssociationMappingRegistrar.DEFAULT_IDENTITY_CHECK_INTERVAL_MS;

    /**
     * @return whether association fields are indexed
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * @param enabled whether association fields are indexed
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * @return the only store whose target nodes are indexed, as {@code protocol://identifier}
     */
    public String getTargetStore() {
        return targetStore;
    }

    /**
     * @param targetStore the only store whose target nodes are indexed, as {@code protocol://identifier}
     */
    public void setTargetStore(String targetStore) {
        this.targetStore = targetStore;
    }

    /**
     * @return how a target node is written in the association field
     */
    public AssociationValueFormat getValueFormat() {
        return valueFormat;
    }

    /**
     * @param valueFormat how a target node is written in the association field
     */
    public void setValueFormat(AssociationValueFormat valueFormat) {
        this.valueFormat = valueFormat;
    }

    /**
     * @return the maximum number of source node ids bound in one SQL {@code IN} list
     */
    public int getQueryBatchSize() {
        return queryBatchSize;
    }

    /**
     * @param queryBatchSize the maximum number of source node ids bound in one SQL {@code IN} list
     */
    public void setQueryBatchSize(int queryBatchSize) {
        this.queryBatchSize = queryBatchSize;
    }

    /**
     * @return the field limit of the index; 0 reads {@code index.mapping.total_fields.limit} from the index settings
     */
    public long getTotalFieldsLimit() {
        return totalFieldsLimit;
    }

    /**
     * @param totalFieldsLimit the field limit of the index; 0 reads it from the index settings
     */
    public void setTotalFieldsLimit(long totalFieldsLimit) {
        this.totalFieldsLimit = totalFieldsLimit;
    }

    /**
     * @return the number of fields kept free under the limit for the properties the repository maps itself
     */
    public int getTotalFieldsHeadroom() {
        return totalFieldsHeadroom;
    }

    /**
     * @param totalFieldsHeadroom the number of fields kept free under the limit
     */
    public void setTotalFieldsHeadroom(int totalFieldsHeadroom) {
        this.totalFieldsHeadroom = totalFieldsHeadroom;
    }

    /**
     * @return whether association fields a node no longer has are removed from its document
     */
    public boolean isClearStaleFields() {
        return clearStaleFields;
    }

    /**
     * @param clearStaleFields whether association fields a node no longer has are removed from its document
     */
    public void setClearStaleFields(boolean clearStaleFields) {
        this.clearStaleFields = clearStaleFields;
    }

    /**
     * @return the delay between two checks that the index behind the name was not recreated, in milliseconds
     */
    public long getIdentityCheckIntervalMs() {
        return identityCheckIntervalMs;
    }

    /**
     * @param identityCheckIntervalMs the delay between two checks that the index behind the name was not recreated, in milliseconds
     */
    public void setIdentityCheckIntervalMs(long identityCheckIntervalMs) {
        this.identityCheckIntervalMs = identityCheckIntervalMs;
    }
}
