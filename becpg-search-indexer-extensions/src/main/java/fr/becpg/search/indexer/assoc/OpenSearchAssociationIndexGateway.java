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

import static org.alfresco.elasticsearch.shared.ElasticsearchConstants.METADATA_INDEXING_LAST_UPDATE;
import static org.alfresco.elasticsearch.shared.ElasticsearchConstants.PROPERTIES;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;

import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.BuiltinScriptLanguage;
import org.opensearch.client.opensearch._types.ErrorCause;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch._types.Script;
import org.opensearch.client.opensearch._types.mapping.Property;
import org.opensearch.client.opensearch._types.mapping.PropertyBase;
import org.opensearch.client.opensearch._types.mapping.TypeMapping;
import org.opensearch.client.opensearch.core.BulkRequest;
import org.opensearch.client.opensearch.core.BulkResponse;
import org.opensearch.client.opensearch.core.MgetRequest;
import org.opensearch.client.opensearch.core.MgetResponse;
import org.opensearch.client.opensearch.core.bulk.BulkOperation;
import org.opensearch.client.opensearch.core.bulk.BulkResponseItem;
import org.opensearch.client.opensearch.core.bulk.UpdateOperation;
import org.opensearch.client.opensearch.core.mget.MultiGetError;
import org.opensearch.client.opensearch.core.mget.MultiGetResponseItem;
import org.opensearch.client.opensearch.indices.GetIndicesSettingsRequest;
import org.opensearch.client.opensearch.indices.GetMappingRequest;
import org.opensearch.client.opensearch.indices.IndexSettings;
import org.opensearch.client.opensearch.indices.IndexState;
import org.opensearch.client.opensearch.indices.PutMappingRequest;
import org.opensearch.client.opensearch.indices.get_mapping.IndexMappingRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link AssociationIndexGateway} on the {@link OpenSearchClient} the upstream indexer configures.
 */
public class OpenSearchAssociationIndexGateway implements AssociationIndexGateway {

    private static final Logger LOGGER = LoggerFactory.getLogger(OpenSearchAssociationIndexGateway.class);

    private static final String PARAM_FIELDS = "fields";
    private static final String PARAM_NOT_MODIFIED_AFTER = "notModifiedAfter";

    /**
     * Removes the fields unless the document was written by a newer run, with the same guard as the upstream reindex upsert, so an older snapshot never removes a field a newer write restored.
     */
    static final String REMOVE_FIELDS_SCRIPT = "if (ctx._source." + METADATA_INDEXING_LAST_UPDATE + " != null && ctx._source."
            + METADATA_INDEXING_LAST_UPDATE + " > params." + PARAM_NOT_MODIFIED_AFTER + ") { ctx.op = 'noop'; } "
            + "else { for (def field : params." + PARAM_FIELDS + ") { ctx._source.remove(field); } }";

    private static final int RETRY_ON_CONFLICT = 3;
    private static final int STATUS_BAD_REQUEST = 400;
    private static final int STATUS_NOT_FOUND = 404;
    private static final String DOCUMENT_MISSING = "document_missing_exception";
    private static final Set<String> PERMANENT_MAPPING_ERRORS = Set.of("illegal_argument_exception", "mapper_parsing_exception");
    private static final String TOTAL_FIELDS_LIMIT_SETTING = "index.mapping.total_fields.limit";
    private static final String UUID_SETTING = "index.uuid";
    private static final String IDENTITY_SEPARATOR = "@";
    private static final String IDENTITY_JOINER = ",";

    private final OpenSearchClient client;

    /**
     * @param client the client configured by the upstream indexer
     */
    public OpenSearchAssociationIndexGateway(OpenSearchClient client) {
        this.client = client;
    }

    @Override
    public IndexMappingSnapshot readMapping(String index) throws IOException {
        GetMappingRequest request = GetMappingRequest.of(builder -> builder.index(index));
        Set<String> fieldNames = new HashSet<>();
        Set<String> associationNames = new HashSet<>();
        long totalFields = 0;
        for (IndexMappingRecord mappingRecord : client.indices().getMapping(request).result().values()) {
            Map<String, Property> properties = propertiesOf(mappingRecord.mappings());
            fieldNames.addAll(properties.keySet());
            associationNames.addAll(associationNamesOf(properties));
            totalFields = Math.max(totalFields, countFields(properties));
        }
        return new IndexMappingSnapshot(fieldNames, associationNames, totalFields);
    }

    @Override
    public long readTotalFieldsLimit(String index) throws IOException {
        // Only the one setting: the typed client cannot read back the custom analyzers of the Alfresco index.
        GetIndicesSettingsRequest request = GetIndicesSettingsRequest.of(builder -> builder.index(index).includeDefaults(true)
                .name(TOTAL_FIELDS_LIMIT_SETTING));
        long limit = 0;
        try {
            for (IndexState state : client.indices().getSettings(request).result().values()) {
                long indexLimit = Math.max(limitOf(state.settings()), limitOf(state.defaults()));
                limit = limit == 0 ? indexLimit : Math.min(limit, indexLimit);
            }
        } catch (RuntimeException e) {
            LOGGER.error("Cannot read index.mapping.total_fields.limit of {}: {}", index, e.getMessage());
            return 0;
        }
        return limit;
    }

    @Override
    public void putAssociationField(String index, String prefixedName) throws IOException {
        Property keyword = Property.of(property -> property.keyword(field -> field.meta(Map.of(META_DECODED_NAME, prefixedName,
                META_FIELD_KIND, FIELD_KIND_ASSOCIATION))));
        PutMappingRequest request = PutMappingRequest.of(builder -> builder.index(index)
                .properties(AssociationMappingRegistrar.encode(prefixedName), keyword));
        try {
            client.indices().putMapping(request);
        } catch (OpenSearchException e) {
            if (isPermanentRejection(e)) {
                throw new AssociationMappingRejectedException("Mapping of " + prefixedName + " refused", e);
            }
            throw new IOException("Mapping of " + prefixedName + " failed with status " + e.status() + ", will be retried", e);
        }
    }

    @Override
    public String readIndexIdentity(String index) throws IOException {
        GetIndicesSettingsRequest request = GetIndicesSettingsRequest.of(builder -> builder.index(index).name(UUID_SETTING));
        Set<String> identities = new TreeSet<>();
        for (Map.Entry<String, IndexState> entry : client.indices().getSettings(request).result().entrySet()) {
            identities.add(entry.getKey() + IDENTITY_SEPARATOR + uuidOf(entry.getValue().settings()));
        }
        return String.join(IDENTITY_JOINER, identities);
    }

    @Override
    public Map<String, Set<String>> readPropertyNames(String index, Collection<String> documentIds) throws IOException {
        MgetRequest request = MgetRequest.of(builder -> builder.index(index).ids(new ArrayList<>(documentIds))
                .sourceIncludes(PROPERTIES));
        MgetResponse<JsonData> response = client.mget(request, JsonData.class);
        return propertyNamesByDocument(response.docs());
    }

    @Override
    public void removeFields(String index, Map<String, Set<String>> encodedFieldsByDocument, long notModifiedAfter)
            throws IOException {
        List<BulkOperation> operations = new ArrayList<>();
        for (Map.Entry<String, Set<String>> entry : encodedFieldsByDocument.entrySet()) {
            operations.add(removeFieldsOperation(index, entry.getKey(), entry.getValue(), notModifiedAfter));
        }
        BulkResponse response = client.bulk(new BulkRequest.Builder().operations(operations).build());
        if (response.errors()) {
            failOnRemovalErrors(response.items());
        }
    }

    /**
     * Collects the property names of the documents found; a failed item fails the whole read, so a document whose previous names are unknown is never written over.
     *
     * @param items the multi-get items
     * @return the recorded names by document id, for the documents found
     * @throws IOException if an item failed (shard unavailable, rejected, timed out)
     */
    static Map<String, Set<String>> propertyNamesByDocument(List<MultiGetResponseItem<JsonData>> items) throws IOException {
        Map<String, Set<String>> namesByDocument = new HashMap<>();
        List<String> failures = new ArrayList<>();
        for (MultiGetResponseItem<JsonData> item : items) {
            if (item.isFailure()) {
                failures.add(describe(item.failure()));
            } else if (item.result().found() && item.result().source() != null) {
                namesByDocument.put(item.result().id(), propertyNamesOf(item.result().source().toJson()));
            }
        }
        if (!failures.isEmpty()) {
            throw new IOException("Cannot read the previous property names of " + String.join(", ", failures));
        }
        return namesByDocument;
    }

    /**
     * Fails when a stale field removal failed for an existing document, so the chunk is retried before it is written.
     *
     * @param items the bulk response items
     * @throws IOException if an item failed for another reason than a missing document
     */
    static void failOnRemovalErrors(List<BulkResponseItem> items) throws IOException {
        List<String> failures = new ArrayList<>();
        for (BulkResponseItem item : items) {
            if (item.error() != null && !isDocumentMissing(item)) {
                LOGGER.warn("Cannot remove stale association fields from document {}: {}", item.id(), item.error().reason());
                failures.add(item.id() + " (" + item.error().type() + ")");
            }
        }
        if (!failures.isEmpty()) {
            throw new IOException("Cannot remove stale association fields from " + String.join(", ", failures));
        }
    }

    /**
     * Tells a deterministic refusal of a mapping (bad field definition, total field limit) from a transient error (timeout, overload, unavailable master), which must be retried.
     *
     * @param e the error returned by the cluster
     * @return whether the same request would be refused again
     */
    static boolean isPermanentRejection(OpenSearchException e) {
        ErrorCause error = e.error();
        return e.status() == STATUS_BAD_REQUEST && error != null && PERMANENT_MAPPING_ERRORS.contains(error.type());
    }

    /**
     * Counts the fields the way {@code index.mapping.total_fields.limit} does: every field, object and sub-field.
     *
     * @param properties a level of the mapping
     * @return the number of fields at and under that level
     */
    static long countFields(Map<String, Property> properties) {
        long count = 0;
        for (Property property : properties.values()) {
            count++;
            if (property._get() instanceof PropertyBase base) {
                count += countFields(nullSafe(base.properties())) + countFields(nullSafe(base.fields()));
            }
        }
        return count;
    }

    /**
     * @param properties the top level of the mapping
     * @return the {@code prefix:localName} of the fields marked as association fields
     */
    static Set<String> associationNamesOf(Map<String, Property> properties) {
        Set<String> names = new HashSet<>();
        for (Property property : properties.values()) {
            if (property._get() instanceof PropertyBase base && base.meta() != null
                    && FIELD_KIND_ASSOCIATION.equals(base.meta().get(META_FIELD_KIND))
                    && base.meta().get(META_DECODED_NAME) != null) {
                names.add(base.meta().get(META_DECODED_NAME));
            }
        }
        return names;
    }

    /**
     * @param source the filtered {@code _source} of a document
     * @return the names listed in its {@code PROPERTIES} field
     */
    static Set<String> propertyNamesOf(JsonValue source) {
        Set<String> names = new HashSet<>();
        if (source instanceof JsonObject object && object.get(PROPERTIES) instanceof JsonArray array) {
            for (JsonValue value : array) {
                if (value instanceof JsonString name) {
                    names.add(name.getString());
                }
            }
        }
        return names;
    }

    private static Map<String, Property> propertiesOf(TypeMapping mapping) {
        return mapping == null ? Map.of() : nullSafe(mapping.properties());
    }

    private static Map<String, Property> nullSafe(Map<String, Property> properties) {
        return properties == null ? Map.of() : properties;
    }

    private static long limitOf(IndexSettings settings) {
        if (settings == null) {
            return 0;
        }
        long nested = settings.index() == null ? 0 : limitOf(settings.index());
        if (settings.mapping() != null && settings.mapping().totalFields() != null
                && settings.mapping().totalFields().limit() != null) {
            return Math.max(nested, settings.mapping().totalFields().limit());
        }
        return nested;
    }

    private static String uuidOf(IndexSettings settings) {
        if (settings == null) {
            return "";
        }
        if (settings.uuid() != null) {
            return settings.uuid();
        }
        return uuidOf(settings.index());
    }

    private static boolean isDocumentMissing(BulkResponseItem item) {
        return item.status() == STATUS_NOT_FOUND || DOCUMENT_MISSING.equals(item.error().type());
    }

    private static String describe(MultiGetError failure) {
        String reason = failure.error() == null ? "" : failure.error().type();
        return failure.id() + " (" + reason + ")";
    }

    private static BulkOperation removeFieldsOperation(String index, String documentId, Set<String> encodedFields,
            long notModifiedAfter) {
        Script script = new Script.Builder().inline(inline -> inline.lang(lang -> lang.builtin(BuiltinScriptLanguage.Painless))
                .params(Map.of(PARAM_FIELDS, JsonData.of(new ArrayList<>(encodedFields)),
                        PARAM_NOT_MODIFIED_AFTER, JsonData.of(notModifiedAfter)))
                .source(REMOVE_FIELDS_SCRIPT))
                .build();
        return new BulkOperation.Builder().update(new UpdateOperation.Builder<Object>()
                .index(index)
                .id(documentId)
                .retryOnConflict(RETRY_ON_CONFLICT)
                .script(script)
                .build())
                .build();
    }
}
