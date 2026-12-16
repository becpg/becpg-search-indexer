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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import org.alfresco.elasticsearch.shared.translator.AlfrescoQualifiedNameTranslator;

/**
 * Builds the consolidated text of an entity from the values of its document, and its fingerprint.
 * <p>
 * One line per configured property that has a value, {@code <localName>: <values>}, in the configured order (name, title,
 * legal names, code, ERP code, description, comments by default): the label tells the model what each value is, and the
 * identifiers stay in the text so that a query naming a code or a legal name lands close to the entity. The text is
 * cut at the maximum length. The fingerprint is the SHA-256 of the text: an entity whose text did not change is not sent
 * again to becpg-ai.
 */
public class EmbeddingTextBuilder {

    private static final String PREFIX_SEPARATOR = ":";
    private static final String LABEL_SEPARATOR = ": ";
    private static final String VALUE_SEPARATOR = ", ";
    private static final String LINE_SEPARATOR = "\n";
    private static final String DIGEST_ALGORITHM = "SHA-256";

    private final List<TextField> fields;
    private final int maxLength;

    /**
     * @param textFields the properties making the text, as {@code prefix:localName}, in order
     * @param maxLength the maximum number of characters of a text
     */
    public EmbeddingTextBuilder(List<String> textFields, int maxLength) {
        List<TextField> list = new ArrayList<>(textFields.size());
        for (String name : textFields) {
            list.add(new TextField(AlfrescoQualifiedNameTranslator.encode(name), name.substring(name.indexOf(PREFIX_SEPARATOR) + 1)));
        }
        this.fields = List.copyOf(list);
        this.maxLength = maxLength;
    }

    /**
     * @return the encoded index fields to read, in order
     */
    public List<String> indexFields() {
        List<String> names = new ArrayList<>(fields.size());
        for (TextField field : fields) {
            names.add(field.indexField());
        }
        return names;
    }

    /**
     * @param values the values of the document, by encoded index field
     * @return the consolidated text, empty when no configured property has a value
     */
    public String buildText(Map<String, List<String>> values) {
        return buildText(values, null);
    }

    /**
     * @param values the values of the document, by encoded index field
     * @param extraLines lines added after the text fields (labels of associations and data lists), or {@code null}
     * @return the consolidated text, empty when no configured property has a value and there is no extra line
     */
    public String buildText(Map<String, List<String>> values, String extraLines) {
        StringBuilder text = new StringBuilder();
        for (TextField field : fields) {
            List<String> fieldValues = nonBlank(values.get(field.indexField()));
            if (!fieldValues.isEmpty()) {
                text.append(field.label()).append(LABEL_SEPARATOR).append(String.join(VALUE_SEPARATOR, fieldValues))
                        .append(LINE_SEPARATOR);
            }
        }
        if (extraLines != null && !extraLines.isBlank()) {
            text.append(extraLines.strip());
        }
        String consolidated = text.toString().strip();
        return consolidated.length() > maxLength ? consolidated.substring(0, maxLength) : consolidated;
    }

    /**
     * @param text a consolidated text
     * @return its SHA-256, in lower case hexadecimal
     */
    public static String fingerprint(String text) {
        try {
            byte[] digest = MessageDigest.getInstance(DIGEST_ALGORITHM).digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("The JVM has no " + DIGEST_ALGORITHM, e);
        }
    }

    private static List<String> nonBlank(List<String> values) {
        List<String> kept = new ArrayList<>();
        if (values != null) {
            for (String value : values) {
                if (value != null && !value.isBlank()) {
                    kept.add(value.strip());
                }
            }
        }
        return kept;
    }

    private record TextField(String indexField, String label) {
    }
}
