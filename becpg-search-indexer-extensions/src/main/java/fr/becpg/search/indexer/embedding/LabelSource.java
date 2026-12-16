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

import java.util.HashMap;
import java.util.Map;

import org.alfresco.elasticsearch.shared.translator.AlfrescoQualifiedNameTranslator;

/**
 * An association whose target labels are added to the vectorised text of an entity, either an association of the entity
 * itself or the association of the rows of one of its data lists, read from the {@code dl_*} nested field of the document.
 *
 * <p>Spec syntax: {@code <assoc>[/option=value...]} or {@code dl_<list>/<assoc>[/option=value...]}, the options being
 * {@code label=<line label>}, {@code sort=<numeric row property, largest first>} and
 * {@code when=<row property>=<value>} (rows kept only when the property has that value).</p>
 *
 * @param listField the encoded nested field of the data list, {@code null} for an association of the entity
 * @param assocField the encoded association field holding the target node references
 * @param label the label of the text line
 * @param sortField the encoded numeric row field sorting the rows, largest first, or {@code null}
 * @param whenField the encoded row field filtering the rows, or {@code null}
 * @param whenValue the value the filter field must have
 */
public record LabelSource(String listField, String assocField, String label, String sortField, String whenField, String whenValue) {

    private static final String DATALIST_PREFIX = "dl_";
    private static final String SEPARATOR = "/";
    private static final String OPTION_SEPARATOR = "=";

    /**
     * @param spec the source, see the class documentation
     * @return the parsed source
     * @throws IllegalArgumentException if the spec is malformed
     */
    public static LabelSource parse(String spec) {
        String[] parts = spec.strip().split(SEPARATOR);
        boolean datalist = parts[0].startsWith(DATALIST_PREFIX);
        int firstOption = datalist ? 2 : 1;
        if (parts[0].isBlank() || (datalist && (parts.length < 2 || parts[1].isBlank()))) {
            throw new IllegalArgumentException("Malformed label source " + spec);
        }
        String assoc = datalist ? parts[1] : parts[0];
        Map<String, String> options = new HashMap<>();
        for (int i = firstOption; i < parts.length; i++) {
            int equals = parts[i].indexOf(OPTION_SEPARATOR);
            if (equals <= 0) {
                throw new IllegalArgumentException("Malformed option " + parts[i] + " of label source " + spec);
            }
            options.put(parts[i].substring(0, equals), parts[i].substring(equals + 1));
        }
        String when = options.get("when");
        String whenField = null;
        String whenValue = null;
        if (when != null) {
            int equals = when.indexOf(OPTION_SEPARATOR);
            if (equals <= 0) {
                throw new IllegalArgumentException("Malformed when option of label source " + spec);
            }
            whenField = encode(when.substring(0, equals));
            whenValue = when.substring(equals + 1);
        }
        String label = options.getOrDefault("label", assoc.substring(assoc.indexOf(':') + 1));
        String sort = options.get("sort");
        return new LabelSource(datalist ? parts[0] : null, encode(assoc), label, sort == null ? null : encode(sort), whenField,
                whenValue);
    }

    /**
     * @return whether the source reads the rows of a data list
     */
    public boolean isDatalist() {
        return listField != null;
    }

    /**
     * @return the top-level field of the entity document to read
     */
    public String entityField() {
        return isDatalist() ? listField : assocField;
    }

    private static String encode(String qname) {
        return AlfrescoQualifiedNameTranslator.encode(qname);
    }
}
