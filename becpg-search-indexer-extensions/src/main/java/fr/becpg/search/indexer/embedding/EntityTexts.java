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

import java.util.List;

/**
 * The texts of one entity: the whole text, vectorised in {@code emb} (similar entities, search on every aspect at
 * once), and the text of each aspect, vectorised in the nested {@code emb_aspects} (search on one aspect).
 *
 * @param whole the whole text, never blank
 * @param aspects the aspect texts, empty when the texts come from the index fields
 */
public record EntityTexts(String whole, List<AspectText> aspects) {

    /**
     * Copies the aspects.
     *
     * @param whole the whole text
     * @param aspects the aspect texts
     */
    public EntityTexts {
        aspects = List.copyOf(aspects);
    }

    /**
     * The text of one aspect.
     *
     * @param name the aspect name
     * @param text its text
     */
    public record AspectText(String name, String text) {
    }

    /**
     * @return the fingerprint of every text, so that a change of one aspect, or of the aspects, gives a new vector
     */
    public String fingerprint() {
        StringBuilder all = new StringBuilder(whole);
        for (AspectText aspect : aspects) {
            all.append('\u0000').append(aspect.name()).append('\u0000').append(aspect.text());
        }
        return EmbeddingTextBuilder.fingerprint(all.toString());
    }
}
