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

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import jakarta.json.Json;
import jakarta.json.JsonValue;

import org.junit.jupiter.api.Test;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch._types.ErrorCause;
import org.opensearch.client.opensearch._types.ErrorResponse;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch._types.mapping.Property;
import org.opensearch.client.opensearch.core.bulk.BulkResponseItem;
import org.opensearch.client.opensearch.core.bulk.OperationType;
import org.opensearch.client.opensearch.core.mget.MultiGetResponseItem;

class OpenSearchAssociationIndexGatewayTest {

    private static final Property KEYWORD = Property.of(property -> property.keyword(field -> field));

    @Test
    void countsFieldsObjectsAndSubFields() {
        Property text = Property.of(property -> property.text(field -> field.fields("untokenized", KEYWORD)));
        Property object = Property.of(property -> property.object(field -> field.properties("inner", KEYWORD)));

        long count = OpenSearchAssociationIndexGateway.countFields(Map.of("a", KEYWORD, "b", text, "c", object));

        assertThat(count).isEqualTo(5);
    }

    @Test
    void recognisesOnlyTheFieldsMarkedAsAssociations() {
        Property association = Property.of(property -> property.keyword(field -> field.meta(Map.of(
                AssociationIndexGateway.META_DECODED_NAME, "bcpg:suppliers",
                AssociationIndexGateway.META_FIELD_KIND, AssociationIndexGateway.FIELD_KIND_ASSOCIATION))));
        Property repositoryProperty = Property.of(property -> property.keyword(field -> field.meta(Map.of(
                AssociationIndexGateway.META_DECODED_NAME, "bcpg:code"))));

        assertThat(OpenSearchAssociationIndexGateway.associationNamesOf(Map.of("bcpg%3Asuppliers", association,
                "bcpg%3Acode", repositoryProperty, "TYPE", KEYWORD))).containsExactly("bcpg:suppliers");
    }

    @Test
    void readsPropertyNamesFromTheSource() {
        JsonValue source = Json.createObjectBuilder()
                .add("PROPERTIES", Json.createArrayBuilder().add("cm:name").add("bcpg:suppliers"))
                .build();

        assertThat(OpenSearchAssociationIndexGateway.propertyNamesOf(source)).containsExactlyInAnyOrder("cm:name", "bcpg:suppliers");
    }

    @Test
    void sourceWithoutPropertiesHasNoName() {
        assertThat(OpenSearchAssociationIndexGateway.propertyNamesOf(Json.createObjectBuilder().build())).isEmpty();
    }

    @Test
    void failedRemovalFailsTheChunk() {
        List<BulkResponseItem> items = List.of(updateItem("a", 200, null), updateItem("b", 429, "es_rejected_execution_exception"));

        assertThrows(IOException.class, () -> OpenSearchAssociationIndexGateway.failOnRemovalErrors(items));
    }

    @Test
    void missingDocumentIsNotARemovalFailure() {
        List<BulkResponseItem> items = List.of(updateItem("a", 404, "document_missing_exception"));

        assertDoesNotThrow(() -> OpenSearchAssociationIndexGateway.failOnRemovalErrors(items));
    }

    @Test
    void failedMultiGetItemFailsTheRead() {
        MultiGetResponseItem<JsonData> failure = MultiGetResponseItem.of(item -> item.failure(error -> error.id("a").index("alfresco")
                .error(cause("no_shard_available_action_exception"))));

        assertThrows(IOException.class, () -> OpenSearchAssociationIndexGateway.propertyNamesByDocument(List.of(failure)));
    }

    @Test
    void documentNotFoundHasNoPreviousNames() throws IOException {
        MultiGetResponseItem<JsonData> missing = MultiGetResponseItem.of(item -> item.result(result -> result.id("a")
                .index("alfresco").found(false)));

        assertThat(OpenSearchAssociationIndexGateway.propertyNamesByDocument(List.of(missing))).isEmpty();
    }

    @Test
    void invalidMappingIsAPermanentRejection() {
        assertThat(OpenSearchAssociationIndexGateway.isPermanentRejection(error(400, "illegal_argument_exception"))).isTrue();
        assertThat(OpenSearchAssociationIndexGateway.isPermanentRejection(error(400, "mapper_parsing_exception"))).isTrue();
    }

    @Test
    void transientMappingErrorIsRetried() {
        assertThat(OpenSearchAssociationIndexGateway.isPermanentRejection(error(503, "process_cluster_event_timeout_exception")))
                .isFalse();
        assertThat(OpenSearchAssociationIndexGateway.isPermanentRejection(error(429, "es_rejected_execution_exception"))).isFalse();
    }

    @Test
    void removalIsGuardedByTheMetadataTimestamp() {
        assertThat(OpenSearchAssociationIndexGateway.REMOVE_FIELDS_SCRIPT)
                .contains("ctx._source.METADATA_INDEXING_LAST_UPDATE > params.notModifiedAfter")
                .contains("ctx.op = 'noop'");
    }

    private static OpenSearchException error(int status, String type) {
        return new OpenSearchException(ErrorResponse.of(response -> response.status(status).error(cause(type))));
    }

    private static ErrorCause cause(String type) {
        return ErrorCause.of(cause -> cause.type(type).reason(type));
    }

    private static BulkResponseItem updateItem(String id, int status, String errorType) {
        return BulkResponseItem.of(item -> {
            item.operationType(OperationType.Update).id(id).index("alfresco").status(status);
            if (errorType != null) {
                item.error(cause(errorType));
            }
            return item;
        });
    }
}
