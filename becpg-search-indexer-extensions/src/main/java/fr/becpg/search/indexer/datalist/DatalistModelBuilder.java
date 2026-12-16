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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import fr.becpg.search.indexer.datalist.M2ModelReader.M2Class;
import fr.becpg.search.indexer.datalist.M2ModelReader.M2Model;

/**
 * Builds the nested data list types from the content models of the repository, as {@code generate-datalist-fields.py}
 * did from a source tree, so that every data list of an instance, those of its client models included, is nested on its
 * entity without editing a file: every type under a root ({@code bcpg:productListItem}...), minus the excluded types and their
 * subtypes, plus the included ones. The fields of a type are the properties and peer associations of the type, of its
 * parents and of their mandatory aspects, up to the content and object roots.
 */
public final class DatalistModelBuilder {

    private static final Logger LOGGER = LoggerFactory.getLogger(DatalistModelBuilder.class);

    private static final String DICTIONARY = "{http://www.alfresco.org/model/dictionary/1.0}";
    private static final Set<String> STOP_CLASSES = Set.of("{http://www.alfresco.org/model/content/1.0}content",
            "{http://www.alfresco.org/model/content/1.0}cmobject", "{http://www.alfresco.org/model/system/1.0}base");
    private static final Map<String, DatalistFieldKind> KINDS = Map.ofEntries(
            Map.entry(DICTIONARY + "text", DatalistFieldKind.TEXT), Map.entry(DICTIONARY + "mltext", DatalistFieldKind.MLTEXT),
            Map.entry(DICTIONARY + "int", DatalistFieldKind.LONG), Map.entry(DICTIONARY + "long", DatalistFieldKind.LONG),
            Map.entry(DICTIONARY + "float", DatalistFieldKind.DOUBLE), Map.entry(DICTIONARY + "double", DatalistFieldKind.DOUBLE),
            Map.entry(DICTIONARY + "boolean", DatalistFieldKind.BOOLEAN), Map.entry(DICTIONARY + "date", DatalistFieldKind.DATE),
            Map.entry(DICTIONARY + "datetime", DatalistFieldKind.DATE), Map.entry(DICTIONARY + "noderef", DatalistFieldKind.NODEREF),
            Map.entry(DICTIONARY + "category", DatalistFieldKind.NODEREF), Map.entry(DICTIONARY + "qname", DatalistFieldKind.KEYWORD),
            Map.entry(DICTIONARY + "locale", DatalistFieldKind.KEYWORD));

    private final Map<String, M2Class> classes = new HashMap<>();
    private final Set<String> types = new HashSet<>();
    private final Map<String, String> prefixByUri = new HashMap<>();

    /**
     * @param models the content models of the repository
     */
    public DatalistModelBuilder(Collection<M2Model> models) {
        for (M2Model model : models) {
            classes.putAll(model.classes());
            types.addAll(model.types());
            prefixByUri.putAll(model.namespaces());
        }
    }

    /**
     * The selection of the nested types, as prefixed names.
     *
     * @param roots the types whose subtypes are nested
     * @param excluded the types left out, with their subtypes
     * @param included the types nested even outside the roots
     */
    public record Selection(List<String> roots, List<String> excluded, List<String> included) {
    }

    /**
     * @param selection the nested types
     * @return the model, types sorted by name
     */
    public DatalistModel build(Selection selection) {
        Set<String> roots = toClarkAll(selection.roots());
        Set<String> excluded = toClarkAll(selection.excluded());
        Set<String> included = toClarkAll(selection.included());
        Map<String, DatalistType> selected = new TreeMap<>();
        for (String type : types) {
            boolean listType = included.contains(type) || descendsFrom(type, roots);
            if (listType && !descendsFrom(type, excluded)) {
                String prefixed = toPrefixed(type);
                List<DatalistField> fields = fieldsOf(type);
                if (prefixed != null && !fields.isEmpty()) {
                    addUnlessFieldTaken(selected, new DatalistType(prefixed, fields));
                }
            }
        }
        dropAbstractRoots(selected, roots);
        return DatalistModel.of(new ArrayList<>(selected.values()));
    }

    /**
     * A root with list subtypes ({@code bcpg:productListItem}) is their abstract parent, never a list of its own; a root
     * without any ({@code survey:surveyList}) is a list.
     */
    private void dropAbstractRoots(Map<String, DatalistType> selected, Set<String> roots) {
        for (String root : roots) {
            String prefixed = toPrefixed(root);
            if (prefixed == null || !selected.containsKey(prefixed)) {
                continue;
            }
            for (String type : types) {
                if (!type.equals(root) && selected.containsKey(toPrefixed(type)) && descendsFrom(type, Set.of(root))) {
                    selected.remove(prefixed);
                    break;
                }
            }
        }
    }

    /**
     * Two list types of different namespaces with the same local name would share their nested field: the first one by
     * name keeps it, the other is left out with a warning.
     */
    private static void addUnlessFieldTaken(Map<String, DatalistType> selected, DatalistType type) {
        for (DatalistType existing : selected.values()) {
            if (existing.fieldName().equals(type.fieldName())) {
                LOGGER.warn("Data list types {} and {} map to the nested field {}: {} is not nested", existing.name(), type.name(),
                        type.fieldName(), type.name());
                return;
            }
        }
        selected.put(type.name(), type);
    }

    private boolean descendsFrom(String type, Set<String> ancestors) {
        Set<String> seen = new HashSet<>();
        String current = type;
        while (current != null && seen.add(current)) {
            if (ancestors.contains(current)) {
                return true;
            }
            M2Class model = classes.get(current);
            current = model == null ? null : model.parent();
        }
        return false;
    }

    private List<DatalistField> fieldsOf(String type) {
        Map<String, DatalistFieldKind> fields = new LinkedHashMap<>();
        for (String name : closure(type)) {
            M2Class model = classes.get(name);
            model.properties().forEach((property, dataType) -> {
                DatalistFieldKind kind = KINDS.get(dataType);
                String prefixed = toPrefixed(property);
                if (kind != null && prefixed != null) {
                    fields.putIfAbsent(prefixed, kind);
                }
            });
            for (String association : model.associations()) {
                String prefixed = toPrefixed(association);
                if (prefixed != null) {
                    fields.putIfAbsent(prefixed, DatalistFieldKind.ASSOC);
                }
            }
        }
        List<DatalistField> sorted = new ArrayList<>();
        new TreeMap<>(fields).forEach((name, kind) -> sorted.add(new DatalistField(name, kind)));
        return sorted;
    }

    private List<String> closure(String type) {
        List<String> ordered = new ArrayList<>();
        List<String> pending = new ArrayList<>(List.of(type));
        while (!pending.isEmpty()) {
            String name = pending.remove(0);
            if (STOP_CLASSES.contains(name) || ordered.contains(name) || !classes.containsKey(name)) {
                continue;
            }
            ordered.add(name);
            M2Class model = classes.get(name);
            pending.addAll(model.mandatoryAspects());
            if (model.parent() != null) {
                pending.add(model.parent());
            }
        }
        return ordered;
    }

    private Set<String> toClarkAll(List<String> prefixedNames) {
        Map<String, String> uriByPrefix = new HashMap<>();
        prefixByUri.forEach((uri, prefix) -> uriByPrefix.put(prefix, uri));
        Set<String> names = new HashSet<>();
        for (String prefixed : prefixedNames) {
            String clark = M2ModelReader.toClark(prefixed, uriByPrefix);
            if (clark != null) {
                names.add(clark);
            }
        }
        return names;
    }

    private String toPrefixed(String clark) {
        int end = clark.indexOf('}');
        String prefix = end < 0 ? null : prefixByUri.get(clark.substring(1, end));
        return prefix == null ? null : prefix + ":" + clark.substring(end + 1);
    }
}
