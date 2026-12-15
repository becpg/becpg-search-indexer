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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Turns the line rows of a chunk into the nested data list fields of each entity document.
 * <p>
 * Every nested field of the model is present for every entity, empty when the entity has no such line, so a partial update clears the lines removed since the last write. Inside an element, a field with one value is written as a scalar and a field with several values (multi-valued property, multilingual text, association with several targets) as an array. Every element starts with the node reference of its line ({@value DatalistType#LINE_ID_FIELD}), so a deleted line leads back to its entity document. A line with no configured value is not written. An entity keeps at most {@code maxLinesPerEntity} lines over all its lists, under the {@code index.mapping.nested_objects.limit} of the index (10 000 by default); the lines beyond are dropped with a WARN.
 */
public class NestedLineAssembler {

    private static final Logger LOGGER = LoggerFactory.getLogger(NestedLineAssembler.class);

    private final DatalistModel model;
    private final int maxLinesPerEntity;

    /**
     * @param model the nested list types and their fields
     * @param maxLinesPerEntity the maximum number of nested lines of one entity document
     */
    public NestedLineAssembler(DatalistModel model, int maxLinesPerEntity) {
        this.model = model;
        this.maxLinesPerEntity = maxLinesPerEntity;
    }

    /**
     * @param entityIds the entities written
     * @param ids the qname ids of the chunk
     * @param lines the lines of these entities, ordered by entity
     * @param values the values of these lines
     * @return the nested fields by entity id, every list type of the model present
     */
    public Map<Long, Map<String, Object>> assemble(Collection<Long> entityIds, QNameIds ids, List<LineRow> lines,
            List<LineValue> values) {
        Map<Long, Map<String, Object>> fieldsByEntity = new HashMap<>();
        for (Long entityId : entityIds) {
            fieldsByEntity.put(entityId, emptyLists());
        }
        Map<Long, List<LineValue>> valuesByLine = groupByLine(values);
        Map<Long, Integer> lineCounts = new HashMap<>();
        for (LineRow line : lines) {
            addLine(fieldsByEntity.get(line.entityId()), line, ids, valuesByLine, lineCounts);
        }
        reportTruncated(lineCounts);
        return fieldsByEntity;
    }

    /**
     * @param typeName the {@code prefix:localName} of the list item type of the line
     * @param lineValues the values of the line
     * @param ids the qname ids of the chunk
     * @return the nested element of the line, by encoded field name, empty when no value is configured
     */
    Map<String, Object> elementOf(String typeName, List<LineValue> lineValues, QNameIds ids) {
        Map<String, List<Object>> valuesByField = new LinkedHashMap<>();
        for (LineValue value : lineValues) {
            Optional<DatalistField> field = ids.name(value.qnameId()).flatMap(name -> model.field(typeName, name));
            if (field.isPresent()) {
                field.get().kind().convert(value.value()).ifPresent(converted -> valuesByField
                        .computeIfAbsent(field.get().encodedName(), name -> new ArrayList<>()).add(converted));
            }
        }
        Map<String, Object> element = new LinkedHashMap<>();
        valuesByField.forEach((name, fieldValues) -> element.put(name, fieldValues.size() == 1 ? fieldValues.get(0) : fieldValues));
        return element;
    }

    private void addLine(Map<String, Object> fields, LineRow line, QNameIds ids, Map<Long, List<LineValue>> valuesByLine,
            Map<Long, Integer> lineCounts) {
        Optional<DatalistType> type = ids.name(line.typeId()).flatMap(model::type);
        if (fields == null || type.isEmpty()) {
            return;
        }
        Map<String, Object> values = elementOf(type.get().name(), valuesByLine.getOrDefault(line.lineId(), List.of()), ids);
        if (values.isEmpty()) {
            return;
        }
        int count = lineCounts.merge(line.entityId(), 1, Integer::sum);
        if (count <= maxLinesPerEntity) {
            nestedList(fields, type.get().fieldName()).add(identifiedElement(line, values));
        }
    }

    private static Map<String, Object> identifiedElement(LineRow line, Map<String, Object> values) {
        Map<String, Object> element = new LinkedHashMap<>();
        element.put(DatalistType.LINE_ID_FIELD, line.lineRef());
        element.putAll(values);
        return element;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> nestedList(Map<String, Object> fields, String fieldName) {
        return (List<Object>) fields.get(fieldName);
    }

    private Map<String, Object> emptyLists() {
        Map<String, Object> fields = new LinkedHashMap<>();
        for (DatalistType type : model.types()) {
            fields.put(type.fieldName(), new ArrayList<>());
        }
        return fields;
    }

    private static Map<Long, List<LineValue>> groupByLine(List<LineValue> values) {
        Map<Long, List<LineValue>> valuesByLine = new HashMap<>();
        for (LineValue value : values) {
            valuesByLine.computeIfAbsent(value.lineId(), id -> new ArrayList<>()).add(value);
        }
        return valuesByLine;
    }

    private void reportTruncated(Map<Long, Integer> lineCounts) {
        lineCounts.forEach((entityId, count) -> {
            if (count > maxLinesPerEntity) {
                LOGGER.warn("Entity node {} has {} data list lines: only the first {} are nested in its document", entityId,
                        count, maxLinesPerEntity);
            }
        });
    }
}
