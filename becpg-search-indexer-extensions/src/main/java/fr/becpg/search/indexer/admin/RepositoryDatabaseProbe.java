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
package fr.becpg.search.indexer.admin;

import java.util.OptionalLong;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Read-only queries on the Alfresco repository database used by the status.
 * <p>
 * Both queries are served by the {@code alf_transaction} index on {@code commit_time_ms} and are portable to MySQL 8 and PostgreSQL.
 */
public class RepositoryDatabaseProbe {

    static final String MAX_COMMIT_TIME_SQL = "SELECT MAX(commit_time_ms) FROM alf_transaction";
    static final String COUNT_TRANSACTIONS_AFTER_SQL = "SELECT COUNT(*) FROM alf_transaction WHERE commit_time_ms > ?";

    private final JdbcTemplate jdbcTemplate;

    /**
     * Creates the probe.
     *
     * @param jdbcTemplate a template on the repository data source
     */
    public RepositoryDatabaseProbe(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Returns the commit time of the latest repository transaction.
     *
     * @return the epoch milliseconds, or empty on an empty repository
     */
    public OptionalLong maxCommitTime() {
        Long max = jdbcTemplate.queryForObject(MAX_COMMIT_TIME_SQL, Long.class);
        return max == null ? OptionalLong.empty() : OptionalLong.of(max);
    }

    /**
     * Counts the transactions committed after a point in time.
     *
     * @param commitTimeMs the exclusive lower bound in epoch milliseconds
     * @return the number of transactions
     */
    public long countTransactionsAfter(long commitTimeMs) {
        Long count = jdbcTemplate.queryForObject(COUNT_TRANSACTIONS_AFTER_SQL, Long.class, commitTimeMs);
        return count == null ? 0L : count;
    }
}
