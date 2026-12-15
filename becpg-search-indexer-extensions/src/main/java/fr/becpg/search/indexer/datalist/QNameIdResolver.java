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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;

import org.alfresco.database.connector.PrefixUriMapper;

/**
 * Resolves model names to their {@code alf_qname} ids with one query per chunk, so the data list and closure queries bind plain ids.
 * <p>
 * Nothing is cached: a qname row appears the first time the repository uses the name (the first packaging line, for instance), and the next chunk sees it.
 */
public class QNameIdResolver {

    static final String SQL = """
            SELECT q.id, ns.uri, q.local_name
            FROM alf_qname q
            JOIN alf_namespace ns ON ns.id = q.ns_id
            WHERE q.local_name IN (:localNames)
            """;

    static final String PARAM_LOCAL_NAMES = "localNames";

    private static final String PREFIX_SEPARATOR = ":";
    private static final int COLUMN_ID = 1;
    private static final int COLUMN_URI = 2;
    private static final int COLUMN_LOCAL_NAME = 3;

    private final NamedParameterJdbcOperations jdbc;
    private final Supplier<PrefixUriMapper> prefixes;

    /**
     * @param jdbc the read-only access to the repository database
     * @param prefixes the current namespace prefix mapping of the indexer
     */
    public QNameIdResolver(NamedParameterJdbcOperations jdbc, Supplier<PrefixUriMapper> prefixes) {
        this.jdbc = jdbc;
        this.prefixes = prefixes;
    }

    /**
     * @param names the {@code prefix:localName} to resolve
     * @return the ids of the names that have a row
     */
    public QNameIds resolve(Collection<String> names) {
        Set<String> wanted = new LinkedHashSet<>(names);
        Map<String, Long> ids = new HashMap<>();
        if (wanted.isEmpty()) {
            return new QNameIds(ids);
        }
        MapSqlParameterSource parameters = new MapSqlParameterSource(PARAM_LOCAL_NAMES, localNamesOf(wanted));
        PrefixUriMapper mapper = prefixes.get();
        jdbc.query(SQL, parameters, resultSet -> {
            String prefix = mapper.getUriMapping(resultSet.getString(COLUMN_URI));
            String name = prefix + PREFIX_SEPARATOR + resultSet.getString(COLUMN_LOCAL_NAME);
            if (prefix != null && wanted.contains(name)) {
                ids.put(name, resultSet.getLong(COLUMN_ID));
            }
        });
        return new QNameIds(ids);
    }

    /**
     * @param names some {@code prefix:localName}
     * @return their distinct local names
     */
    static List<String> localNamesOf(Collection<String> names) {
        Set<String> localNames = new LinkedHashSet<>();
        for (String name : names) {
            localNames.add(name.substring(name.indexOf(PREFIX_SEPARATOR) + 1));
        }
        return new ArrayList<>(localNames);
    }
}
