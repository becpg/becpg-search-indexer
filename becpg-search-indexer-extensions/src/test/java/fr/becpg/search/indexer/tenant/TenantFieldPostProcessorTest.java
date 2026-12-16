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
package fr.becpg.search.indexer.tenant;

import static org.alfresco.elasticsearch.shared.ElasticsearchConstants.PROPERTIES;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;

import org.alfresco.indexing.shared.extractor.EncodedFields;
import org.junit.jupiter.api.Test;

class TenantFieldPostProcessorTest {

    private int delegateCalls;
    private final TenantFieldPostProcessor processor = new TenantFieldPostProcessor(fields -> delegateCalls++);

    @Test
    void writesTheDefaultDomainWithoutMarker() {
        EncodedFields fields = new EncodedFields();
        fields.put(PROPERTIES, Set.of("cm:title"));

        processor.postProcessFields(fields);

        Map<String, Object> mapping = fields.getEncodedMapping();
        assertThat(mapping).containsEntry(TenantDomain.FIELD, TenantDomain.DEFAULT);
        assertThat(mapping.get(PROPERTIES)).isEqualTo(Set.of("cm:title"));
        assertThat(delegateCalls).isEqualTo(1);
    }

    @Test
    void movesTheMarkerToTheTenantField() {
        EncodedFields fields = new EncodedFields();
        fields.put(TenantMarker.PROPERTY, "acme");
        fields.put(PROPERTIES, Set.of("cm:title", TenantMarker.PROPERTY));

        processor.postProcessFields(fields);

        Map<String, Object> mapping = fields.getEncodedMapping();
        assertThat(mapping).containsEntry(TenantDomain.FIELD, "acme").doesNotContainKey(TenantMarker.PROPERTY);
        assertThat(mapping.get(PROPERTIES)).isEqualTo(Set.of("cm:title"));
    }
}
