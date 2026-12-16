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
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import fr.becpg.search.indexer.closure.EntityDocumentGateway;

/**
 * Texts read from the indexed document: the text fields ({@code becpg.embedding.text-fields}) and, when configured, the
 * labels of the associations and data list rows ({@link EntityLabelEnricher}). No aspect: one vector per entity. Used
 * without repository ({@code becpg.embedding.text-source=index}).
 */
public class IndexTextSource implements EntityTextSource {

    private final EntityDocumentGateway gateway;
    private final EmbeddingTextBuilder textBuilder;
    private final EntityLabelEnricher enricher;

    /**
     * @param gateway reads the text fields
     * @param textBuilder builds the text
     * @param enricher adds the labels, {@code null} for none
     */
    public IndexTextSource(EntityDocumentGateway gateway, EmbeddingTextBuilder textBuilder, EntityLabelEnricher enricher) {
        this.gateway = gateway;
        this.textBuilder = textBuilder;
        this.enricher = enricher;
    }

    @Override
    public Map<String, EntityTexts> texts(String index, Collection<String> documentIds) throws IOException {
        Map<String, Map<String, List<String>>> sources = gateway.readKeywordFields(index, documentIds, textBuilder.indexFields());
        Map<String, String> labels = enricher == null ? Map.of() : enricher.enrich(index, sources.keySet());
        Map<String, EntityTexts> texts = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, List<String>>> source : sources.entrySet()) {
            String text = textBuilder.buildText(source.getValue(), labels.get(source.getKey()));
            if (!text.isEmpty()) {
                texts.put(source.getKey(), new EntityTexts(text, List.of()));
            }
        }
        return texts;
    }
}
