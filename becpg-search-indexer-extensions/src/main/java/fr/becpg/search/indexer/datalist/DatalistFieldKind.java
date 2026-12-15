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

import java.util.Locale;
import java.util.Optional;

/**
 * How a field of a data list line is mapped and converted, from the model data type of the property (or {@link #ASSOC} for a peer association).
 */
public enum DatalistFieldKind {

    /** Peer association: the target node references, {@code keyword}. */
    ASSOC,
    /** {@code d:noderef}, {@code d:category}: the stored node reference, {@code keyword}. */
    NODEREF,
    /** {@code d:text}: {@code keyword} plus a {@code .text} sub-field. */
    TEXT,
    /** {@code d:mltext}: every locale value, {@code keyword} plus a {@code .text} sub-field. */
    MLTEXT,
    /** {@code d:qname}, {@code d:locale}: {@code keyword}. */
    KEYWORD,
    /** {@code d:int}, {@code d:long}: {@code long}. */
    LONG,
    /** {@code d:float}, {@code d:double}: {@code double}. */
    DOUBLE,
    /** {@code d:boolean}: {@code boolean}. */
    BOOLEAN,
    /** {@code d:date}, {@code d:datetime}: {@code date}, from the stored ISO 8601 string. */
    DATE;

    /**
     * @param token the kind as written in the fields file, case-insensitive
     * @return the kind, empty when unknown
     */
    public static Optional<DatalistFieldKind> fromToken(String token) {
        for (DatalistFieldKind kind : values()) {
            if (kind.name().equalsIgnoreCase(token)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }

    /**
     * @return whether the values come from {@code alf_node_assoc} rather than {@code alf_node_properties}
     */
    public boolean isAssociation() {
        return this == ASSOC;
    }

    /**
     * @return whether the field gets a {@code .text} sub-field analysed with the standard analyzer
     */
    public boolean hasTextSubField() {
        return this == TEXT || this == MLTEXT;
    }

    /**
     * @return whether the field is mapped as a {@code keyword}
     */
    public boolean isKeyword() {
        return this == ASSOC || this == NODEREF || this == TEXT || this == MLTEXT || this == KEYWORD;
    }

    /**
     * Converts a stored value to the value written in the index.
     *
     * @param raw the value read from the database: a {@link Boolean}, a {@link Number} or a {@link String}
     * @return the indexed value, empty when the stored value does not fit the field type
     */
    public Optional<Object> convert(Object raw) {
        if (raw == null) {
            return Optional.empty();
        }
        return switch (this) {
        case LONG -> toLong(raw);
        case DOUBLE -> toDouble(raw);
        case BOOLEAN -> toBoolean(raw);
        default -> toText(raw);
        };
    }

    private static Optional<Object> toLong(Object raw) {
        if (raw instanceof Number number) {
            return Optional.of(number.longValue());
        }
        try {
            return Optional.of(Long.parseLong(raw.toString().trim()));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static Optional<Object> toDouble(Object raw) {
        double value;
        if (raw instanceof Number number) {
            value = number.doubleValue();
        } else {
            try {
                value = Double.parseDouble(raw.toString().trim());
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }
        return Double.isFinite(value) ? Optional.of(value) : Optional.empty();
    }

    private static Optional<Object> toBoolean(Object raw) {
        if (raw instanceof Boolean bool) {
            return Optional.of(bool);
        }
        String text = raw.toString().trim().toLowerCase(Locale.ROOT);
        if (Boolean.TRUE.toString().equals(text) || Boolean.FALSE.toString().equals(text)) {
            return Optional.of(Boolean.valueOf(text));
        }
        return Optional.empty();
    }

    private static Optional<Object> toText(Object raw) {
        String text = raw.toString();
        return text.isEmpty() ? Optional.empty() : Optional.of(text);
    }
}
