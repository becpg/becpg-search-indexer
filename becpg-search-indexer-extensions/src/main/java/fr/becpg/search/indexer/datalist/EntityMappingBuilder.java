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

import java.util.LinkedHashMap;
import java.util.Map;

import org.opensearch.client.opensearch._types.mapping.Property;

import fr.becpg.search.indexer.closure.ClosureFields;

/**
 * Builds the mapping of the beCPG entity fields: one {@code nested} field per data list type, one {@code keyword} field per closure.
 * <p>
 * Inside a nested field, {@value DatalistType#LINE_ID_FIELD} is the {@code keyword} node reference of the line and each line field keeps the encoded name of the upstream property fields. Associations, node references and texts are {@code keyword}; texts also get a {@code .text} sub-field with the standard analyzer and keep only the first {@value #IGNORE_ABOVE} characters as keyword, under the Lucene term limit of 32 766 bytes.
 */
public class EntityMappingBuilder {

    /** Longest text value indexed as a keyword term, in characters. */
    static final int IGNORE_ABOVE = 8191;

    /** Name of the analysed sub-field of the text fields. */
    public static final String TEXT_SUB_FIELD = "text";

    private static final String STANDARD_ANALYZER = "standard";

    /**
     * @param model the nested list types, empty when the data lists are not indexed
     * @param closures whether the closure fields are indexed
     * @return the top-level fields to map, by name
     */
    public Map<String, Property> build(DatalistModel model, boolean closures) {
        Map<String, Property> properties = new LinkedHashMap<>();
        for (DatalistType type : model.types()) {
            properties.put(type.fieldName(), nestedProperty(type));
        }
        if (closures) {
            for (String field : ClosureFields.allFields()) {
                properties.put(field, Property.of(property -> property.keyword(keyword -> keyword)));
            }
        }
        return properties;
    }

    /**
     * @param kind how a line field is indexed
     * @return its mapping
     */
    static Property propertyOf(DatalistFieldKind kind) {
        return switch (kind) {
        case LONG -> Property.of(property -> property.long_(number -> number));
        case DOUBLE -> Property.of(property -> property.double_(number -> number));
        case BOOLEAN -> Property.of(property -> property.boolean_(bool -> bool));
        case DATE -> Property.of(property -> property.date(date -> date));
        case TEXT, MLTEXT -> textProperty();
        default -> Property.of(property -> property.keyword(keyword -> keyword));
        };
    }

    private static Property nestedProperty(DatalistType type) {
        Map<String, Property> lineFields = new LinkedHashMap<>();
        lineFields.put(DatalistType.LINE_ID_FIELD, Property.of(property -> property.keyword(keyword -> keyword)));
        for (DatalistField field : type.fields()) {
            lineFields.put(field.encodedName(), propertyOf(field.kind()));
        }
        return Property.of(property -> property.nested(nested -> nested.properties(lineFields)));
    }

    private static Property textProperty() {
        Property analysed = Property.of(property -> property.text(text -> text.analyzer(STANDARD_ANALYZER)));
        return Property.of(property -> property.keyword(keyword -> keyword.ignoreAbove(IGNORE_ABOVE)
                .fields(TEXT_SUB_FIELD, analysed)));
    }
}
