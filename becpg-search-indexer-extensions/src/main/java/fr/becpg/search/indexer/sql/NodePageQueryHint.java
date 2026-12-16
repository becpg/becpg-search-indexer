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
package fr.becpg.search.indexer.sql;

import java.util.regex.Pattern;

/**
 * Adds MySQL optimizer hints to the node page query of the one-shot {@code reindexByIds} job.
 * <p>
 * The upstream database connector pages the nodes by id ({@code an.id >= :from ... order by an.id limit n}) with a join
 * on {@code alf_store}. MySQL 8 drives that join from the two store rows and sorts the whole remaining id range for every
 * page: 6 to 10 s per page of 1000 nodes on a 3 M node repository, about 8 hours for a first indexing. Starting from
 * {@code alf_node} in primary key order without hash join reads only the page: 50 ms. Queries filtered on the commit time
 * (continuous indexing, {@code reindexByDate}) are left alone: for them the transaction range is the selective part.
 */
public final class NodePageQueryHint {

    static final String HINT = "/*+ JOIN_PREFIX(an) NO_BNL() NO_HASH_JOIN() */";

    static final String DATE_WINDOW_HINT = "/*+ JOIN_PREFIX(at) */";

    private static final Pattern NODE_SELECT = Pattern.compile("^(\\s*select)(\\s+an\\.\\*)", Pattern.CASE_INSENSITIVE);
    private static final String HINT_START = "/*+";
    private static final String ID_PAGING = "order by an.id";
    private static final String ID_RANGE = "an.id >=";
    private static final String COMMIT_TIME = "commit_time_ms >=";

    private NodePageQueryHint() {
    }

    /**
     * @param sql a statement about to be prepared
     * @return the statement with the hints of its kind of node page, unchanged when it is not a node page
     */
    public static String apply(String sql) {
        if (sql == null || sql.contains(HINT_START) || !isNodePage(sql)) {
            return sql;
        }
        String hint = sql.contains(COMMIT_TIME) ? DATE_WINDOW_HINT : HINT;
        return NODE_SELECT.matcher(sql).replaceFirst("$1 " + hint + "$2");
    }

    /**
     * A page of nodes ordered by id, from an id cursor or a commit time window (the first page of a window has no
     * id cursor yet). Without a commit time filter (reindexByIds) MySQL must read alf_node in primary key
     * order; with one (continuous windows, reindexByDate) it must start from the transactions of the window through
     * the commit time index instead of walking the remaining node ids: 3.5 to 8.8 s became 51 ms on 3 M nodes.
     */
    static boolean isNodePage(String sql) {
        return NODE_SELECT.matcher(sql).find() && sql.contains(ID_PAGING) && (sql.contains(ID_RANGE) || sql.contains(COMMIT_TIME));
    }
}
