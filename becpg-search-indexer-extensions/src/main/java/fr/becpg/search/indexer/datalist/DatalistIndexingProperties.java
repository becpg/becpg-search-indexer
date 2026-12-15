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

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the nested data lists ({@code becpg.datalist.*}) and of the entity enrichment shared with the closures.
 */
@ConfigurationProperties(prefix = DatalistIndexingProperties.PREFIX)
public class DatalistIndexingProperties {

    /** Property prefix of the data list settings. */
    public static final String PREFIX = "becpg.datalist";

    private static final String DEFAULT_STORE = "workspace://SpacesStore";
    private static final int DEFAULT_QUERY_BATCH_SIZE = 200;
    private static final int DEFAULT_UPDATE_BATCH_SIZE = 100;
    private static final int DEFAULT_MAX_LINES_PER_ENTITY = 9_000;
    private static final long DEFAULT_IDENTITY_CHECK_INTERVAL_MS = 60_000;

    private boolean enabled;
    private String fieldsFile = "";
    private String store = DEFAULT_STORE;
    private int queryBatchSize = DEFAULT_QUERY_BATCH_SIZE;
    private int updateBatchSize = DEFAULT_UPDATE_BATCH_SIZE;
    private int maxLinesPerEntity = DEFAULT_MAX_LINES_PER_ENTITY;
    private long identityCheckIntervalMs = DEFAULT_IDENTITY_CHECK_INTERVAL_MS;

    /**
     * @return whether the data lists are nested on the entity documents
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * @param enabled whether the data lists are nested on the entity documents
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * @return the location of the generated data list fields file ({@code generate-datalist-fields.py})
     */
    public String getFieldsFile() {
        return fieldsFile;
    }

    /**
     * @param fieldsFile the location of the generated data list fields file
     */
    public void setFieldsFile(String fieldsFile) {
        this.fieldsFile = fieldsFile;
    }

    /**
     * @return the only store whose entities and targets are written, as {@code protocol://identifier}
     */
    public String getStore() {
        return store;
    }

    /**
     * @param store the only store whose entities and targets are written, as {@code protocol://identifier}
     */
    public void setStore(String store) {
        this.store = store;
    }

    /**
     * @return the maximum number of node ids bound in one SQL {@code IN} list
     */
    public int getQueryBatchSize() {
        return queryBatchSize;
    }

    /**
     * @param queryBatchSize the maximum number of node ids bound in one SQL {@code IN} list
     */
    public void setQueryBatchSize(int queryBatchSize) {
        this.queryBatchSize = queryBatchSize;
    }

    /**
     * @return the maximum number of documents of one partial update bulk
     */
    public int getUpdateBatchSize() {
        return updateBatchSize;
    }

    /**
     * @param updateBatchSize the maximum number of documents of one partial update bulk
     */
    public void setUpdateBatchSize(int updateBatchSize) {
        this.updateBatchSize = updateBatchSize;
    }

    /**
     * @return the maximum number of nested lines of one entity document, under {@code index.mapping.nested_objects.limit}
     */
    public int getMaxLinesPerEntity() {
        return maxLinesPerEntity;
    }

    /**
     * @param maxLinesPerEntity the maximum number of nested lines of one entity document
     */
    public void setMaxLinesPerEntity(int maxLinesPerEntity) {
        this.maxLinesPerEntity = maxLinesPerEntity;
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
}
