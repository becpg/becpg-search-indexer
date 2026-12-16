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

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

import org.alfresco.indexing.shared.ElasticsearchFieldsPostProcessor;
import org.alfresco.indexing.shared.extractor.EncodedFields;

/**
 * Writes {@value TenantDomain#FIELD} on every node document: the tenant carried by the {@link TenantMarker}, or {@value TenantDomain#DEFAULT} when the node has none. Removes the marker from the fields and from {@code PROPERTIES}, so it is never indexed.
 * <p>
 * Decorates the upstream post-processor (the tags), which keeps running first.
 */
public class TenantFieldPostProcessor implements ElasticsearchFieldsPostProcessor {

    private final ElasticsearchFieldsPostProcessor delegate;

    /**
     * @param delegate the upstream post-processor
     */
    public TenantFieldPostProcessor(ElasticsearchFieldsPostProcessor delegate) {
        this.delegate = delegate;
    }

    @Override
    public void postProcessFields(EncodedFields fields) {
        delegate.postProcessFields(fields);
        Optional<Object> marker = fields.remove(TenantMarker.PROPERTY);
        fields.put(TenantDomain.FIELD, marker.map(String::valueOf).orElse(TenantDomain.DEFAULT));
        fields.get(PROPERTIES).ifPresent(names -> removeMarkerName(fields, names));
    }

    /**
     * @return the upstream post-processor
     */
    public ElasticsearchFieldsPostProcessor getDelegate() {
        return delegate;
    }

    private static void removeMarkerName(EncodedFields fields, Object names) {
        if (names instanceof Collection<?> collection && collection.contains(TenantMarker.PROPERTY)) {
            Set<Object> kept = new LinkedHashSet<>(collection);
            kept.remove(TenantMarker.PROPERTY);
            fields.put(PROPERTIES, kept);
        }
    }
}
