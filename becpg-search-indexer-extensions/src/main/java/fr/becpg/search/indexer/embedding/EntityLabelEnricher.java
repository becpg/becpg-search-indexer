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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.json.JsonArray;
import jakarta.json.JsonNumber;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;

import org.alfresco.elasticsearch.shared.translator.AlfrescoQualifiedNameTranslator;

/**
 * Adds to the vectorised text of an entity the labels its document only holds as node references: the targets of some
 * associations (product hierarchy, suppliers, origin) and of the rows of some data lists (ingredients, claims). Each target
 * is read once per batch from the same index, with an optional qualifier read from a second hop (the technological
 * function of an ingredient) and an optional description.
 *
 * <p>Without these labels the text of most raw materials is their name and code: the ingredient list, which says what a
 * raw material is and does, is a list of node references.</p>
 */
public class EntityLabelEnricher {

    private static final String LINE_SEPARATOR = "\n";
    private static final String LABEL_SEPARATOR = ": ";
    private static final String VALUE_SEPARATOR = ", ";
    private static final String ROW_SEPARATOR = "; ";
    private static final String DESCRIPTION_SEPARATOR = " - ";
    private static final String NODE_REF_SEPARATOR = "/";
    private static final String QUALIFIERS_LABEL = "functions";
    private static final String NO_VALUE = "/";
    private static final int READ_CHUNK = 500;

    private final LabelSourceGateway gateway;
    private final Settings settings;
    private final List<String> entityFields;
    private final List<String> targetFields;

    /**
     * The enrichment settings.
     *
     * @param sources the associations and data list associations whose target labels are added
     * @param labelFields the properties of a target holding its label, the first one with a value wins
     * @param qualifierField the association of a target whose own label qualifies it (ingredient function), or {@code null}
     * @param descriptionField the property of a target describing it, or {@code null}
     * @param maxValues the maximum number of labels per line
     * @param maxDescriptionLength the maximum number of characters of a target description
     */
    public record Settings(List<LabelSource> sources, List<String> labelFields, String qualifierField, String descriptionField,
            int maxValues, int maxDescriptionLength) {
    }

    /**
     * @param gateway the search engine reads
     * @param settings the enrichment settings, property names as {@code prefix:localName}
     */
    public EntityLabelEnricher(LabelSourceGateway gateway, Settings settings) {
        this.gateway = gateway;
        this.settings = new Settings(List.copyOf(settings.sources()), encodeAll(settings.labelFields()),
                encode(settings.qualifierField()), encode(settings.descriptionField()), settings.maxValues(),
                settings.maxDescriptionLength());
        Set<String> fields = new LinkedHashSet<>();
        for (LabelSource source : settings.sources()) {
            fields.add(source.entityField());
        }
        this.entityFields = List.copyOf(fields);
        List<String> targets = new ArrayList<>(this.settings.labelFields());
        addIfPresent(targets, this.settings.qualifierField());
        addIfPresent(targets, this.settings.descriptionField());
        this.targetFields = List.copyOf(targets);
    }

    /**
     * @param index the index or alias name
     * @param documentIds the entity documents
     * @return the lines to add to the text of each entity that has labels
     * @throws IOException if the search engine cannot be reached
     */
    public Map<String, String> enrich(String index, Collection<String> documentIds) throws IOException {
        if (settings.sources().isEmpty() || documentIds.isEmpty()) {
            return Map.of();
        }
        Map<String, JsonObject> entities = gateway.readSources(index, documentIds, entityFields);
        Set<String> targetIds = new LinkedHashSet<>();
        for (JsonObject entity : entities.values()) {
            targetIds.addAll(referencedIds(entity));
        }
        Map<String, JsonObject> targets = readAll(index, targetIds, targetFields);
        Map<String, String> qualifiers = readQualifiers(index, targets);
        Map<String, String> lines = new HashMap<>();
        for (Map.Entry<String, JsonObject> entity : entities.entrySet()) {
            String text = linesOf(entity.getValue(), targets, qualifiers);
            if (!text.isEmpty()) {
                lines.put(entity.getKey(), text);
            }
        }
        return lines;
    }

    /**
     * @param entity the source of an entity document
     * @return the node ids of the targets of every label source
     */
    Set<String> referencedIds(JsonObject entity) {
        Set<String> ids = new LinkedHashSet<>();
        for (LabelSource source : settings.sources()) {
            for (String reference : referencesOf(entity, source)) {
                ids.add(nodeId(reference));
            }
        }
        return ids;
    }

    /**
     * @param entity the source of an entity document
     * @param targets the sources of the targets, by node id
     * @param qualifiers the qualifier label of the targets, by node id
     * @return one line per label source with labels, then the distinct qualifiers, empty when no label was found
     */
    String linesOf(JsonObject entity, Map<String, JsonObject> targets, Map<String, String> qualifiers) {
        List<String> lines = new ArrayList<>();
        Set<String> allQualifiers = new LinkedHashSet<>();
        for (LabelSource source : settings.sources()) {
            Set<String> values = new LinkedHashSet<>();
            for (String reference : referencesOf(entity, source)) {
                String id = nodeId(reference);
                String label = labelOf(targets.get(id));
                if (label != null && values.size() < settings.maxValues()) {
                    String qualifier = qualifiers.get(id);
                    values.add(decorate(label, qualifier, targets.get(id)));
                    if (qualifier != null) {
                        allQualifiers.add(qualifier);
                    }
                }
            }
            if (!values.isEmpty()) {
                lines.add(source.label() + LABEL_SEPARATOR + String.join(source.isDatalist() ? ROW_SEPARATOR : VALUE_SEPARATOR, values));
            }
        }
        if (!allQualifiers.isEmpty()) {
            lines.add(QUALIFIERS_LABEL + LABEL_SEPARATOR + String.join(VALUE_SEPARATOR, allQualifiers));
        }
        return String.join(LINE_SEPARATOR, lines);
    }

    private String decorate(String label, String qualifier, JsonObject target) {
        StringBuilder value = new StringBuilder(label);
        if (qualifier != null) {
            value.append(" (").append(qualifier).append(')');
        }
        String description = settings.descriptionField() == null ? null : firstString(target.get(settings.descriptionField()));
        if (description != null && !description.equalsIgnoreCase(label)) {
            value.append(DESCRIPTION_SEPARATOR)
                    .append(description, 0, Math.min(description.length(), settings.maxDescriptionLength()));
        }
        return value.toString();
    }

    private Map<String, String> readQualifiers(String index, Map<String, JsonObject> targets) throws IOException {
        if (settings.qualifierField() == null) {
            return Map.of();
        }
        Map<String, String> qualifierIdByTarget = new HashMap<>();
        for (Map.Entry<String, JsonObject> target : targets.entrySet()) {
            String reference = firstString(target.getValue().get(settings.qualifierField()));
            if (reference != null) {
                qualifierIdByTarget.put(target.getKey(), nodeId(reference));
            }
        }
        Map<String, JsonObject> qualifierSources = readAll(index, new LinkedHashSet<>(qualifierIdByTarget.values()),
                settings.labelFields());
        Map<String, String> qualifiers = new HashMap<>();
        for (Map.Entry<String, String> entry : qualifierIdByTarget.entrySet()) {
            String label = labelOf(qualifierSources.get(entry.getValue()));
            if (label != null && !NO_VALUE.equals(label)) {
                qualifiers.put(entry.getKey(), label);
            }
        }
        return qualifiers;
    }

    private Map<String, JsonObject> readAll(String index, Collection<String> ids, List<String> fields) throws IOException {
        Map<String, JsonObject> sources = new HashMap<>();
        List<String> all = new ArrayList<>(ids);
        for (int from = 0; from < all.size(); from += READ_CHUNK) {
            sources.putAll(gateway.readSources(index, all.subList(from, Math.min(all.size(), from + READ_CHUNK)), fields));
        }
        return sources;
    }

    private String labelOf(JsonObject target) {
        if (target == null) {
            return null;
        }
        for (String field : settings.labelFields()) {
            String value = firstString(target.get(field));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static List<String> referencesOf(JsonObject entity, LabelSource source) {
        JsonValue value = entity.get(source.entityField());
        if (!source.isDatalist()) {
            return strings(value);
        }
        List<JsonObject> rows = new ArrayList<>();
        for (JsonValue row : asArray(value)) {
            if (row instanceof JsonObject object && kept(object, source)) {
                rows.add(object);
            }
        }
        if (source.sortField() != null) {
            rows.sort(Comparator.comparingDouble((JsonObject row) -> numberOf(row.get(source.sortField()))).reversed());
        }
        List<String> references = new ArrayList<>();
        for (JsonObject row : rows) {
            references.addAll(strings(row.get(source.assocField())));
        }
        return references;
    }

    private static boolean kept(JsonObject row, LabelSource source) {
        if (source.whenField() == null) {
            return true;
        }
        JsonValue value = row.get(source.whenField());
        String text = value instanceof JsonString string ? string.getString() : value == null ? null : value.toString();
        return source.whenValue().equals(text);
    }

    private static double numberOf(JsonValue value) {
        return value instanceof JsonNumber number ? number.doubleValue() : 0d;
    }

    private static List<JsonValue> asArray(JsonValue value) {
        if (value instanceof JsonArray array) {
            return array;
        }
        return value == null || value == JsonValue.NULL ? List.of() : List.of(value);
    }

    private static List<String> strings(JsonValue value) {
        List<String> strings = new ArrayList<>();
        for (JsonValue element : asArray(value)) {
            if (element instanceof JsonString string && !string.getString().isBlank()) {
                strings.add(string.getString().strip());
            }
        }
        return strings;
    }

    private static String firstString(JsonValue value) {
        List<String> strings = strings(value);
        return strings.isEmpty() ? null : strings.get(0);
    }

    /**
     * @param reference a node reference ({@code workspace://SpacesStore/<uuid>}) or a bare node uuid
     * @return the node uuid, the document id
     */
    static String nodeId(String reference) {
        return reference.substring(reference.lastIndexOf(NODE_REF_SEPARATOR) + 1);
    }

    private static void addIfPresent(List<String> list, String value) {
        if (value != null) {
            list.add(value);
        }
    }

    private static List<String> encodeAll(List<String> names) {
        List<String> encoded = new ArrayList<>(names.size());
        for (String name : names) {
            encoded.add(encode(name));
        }
        return List.copyOf(encoded);
    }

    private static String encode(String name) {
        return name == null || name.isBlank() ? null : AlfrescoQualifiedNameTranslator.encode(name);
    }

}
