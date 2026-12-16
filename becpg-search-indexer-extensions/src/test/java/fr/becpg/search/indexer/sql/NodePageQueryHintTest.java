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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;


import java.lang.reflect.Field;
import java.util.Collections;
import java.util.IdentityHashMap;

import org.alfresco.database.connector.AlfrescoMetadataRepository;
import org.alfresco.database.connector.JdbcMetadataRepository;
import org.alfresco.database.connector.MetadataRepositoryTransactionDecorator;
import org.alfresco.database.connector.SqlMetadataRepository;
import org.alfresco.database.connector.MetadataRepositoryCachingDecorator;
import org.alfresco.database.connector.config.DatabaseProperties;
import org.alfresco.reindexing.retry.RetryProxyFactory;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.backoff.ExponentialBackOff;
import org.springframework.jdbc.core.JdbcOperations;

class NodePageQueryHintTest {

    private static final String BY_ID = "select   an.*,   tq.local_name as type_name from alf_node an inner join alf_store store"
            + " where 1=1 and an.id >= ? and an.id <= ? order by an.id limit 1000 offset 0";
    private static final String BY_DATE = "select   an.*, at.commit_time_ms as timestamp from alf_node an where an.id >= ?"
            + " and at.commit_time_ms >= ? and at.commit_time_ms <= ? order by an.id limit 200";

    @Test
    void theNodePageByIdGetsTheHints() {
        assertTrue(NodePageQueryHint.apply(BY_ID).startsWith("select " + NodePageQueryHint.HINT + "   an.*,"));
    }

    @Test
    void aPageFilteredOnTheCommitTimeStartsFromTheTransactions() {
        assertTrue(NodePageQueryHint.apply(BY_DATE).startsWith("select " + NodePageQueryHint.DATE_WINDOW_HINT + "   an.*,"));
    }

    @Test
    void theFirstPageOfADateWindowStartsFromTheTransactionsToo() {
        String firstPage = "select   an.*, at.commit_time_ms as timestamp from alf_node an where 1=1"
                + " and at.commit_time_ms >= ? and at.commit_time_ms <= ? order by an.id limit 200 offset 0";
        assertTrue(NodePageQueryHint.apply(firstPage).startsWith("select " + NodePageQueryHint.DATE_WINDOW_HINT));
    }

    @Test
    void otherStatementsAndHintedOnesAreLeftAlone() {
        String other = "select id from alf_qname where local_name = ?";
        assertSame(other, NodePageQueryHint.apply(other));
        String hinted = NodePageQueryHint.apply(BY_ID);
        assertEquals(hinted, NodePageQueryHint.apply(hinted));
    }

    @Test
    void theNamedParameterTemplateParsesTheHintedStatement() {
        HintingNamedParameterJdbcTemplate template = new HintingNamedParameterJdbcTemplate(mock(JdbcOperations.class));

        assertTrue(template.getParsedSql(BY_ID).toString().contains(NodePageQueryHint.HINT));
        assertTrue(template.getParsedSql(BY_DATE).toString().contains(NodePageQueryHint.DATE_WINDOW_HINT));
    }

    @Test
    void theConnectorRepositoryBehindItsDecoratorsGetsTheHintingTemplate() throws ReflectiveOperationException {
        SqlMetadataRepository repository = new SqlMetadataRepository(new JdbcTemplate(), new DatabaseProperties());
        ProxyFactory proxyFactory = new ProxyFactory(new MetadataRepositoryTransactionDecorator(repository, new TransactionTemplate()));
        proxyFactory.addInterface(AlfrescoMetadataRepository.class);

        int installed = NodePageHintConfiguration.install(proxyFactory.getProxy(),
                Collections.newSetFromMap(new IdentityHashMap<>()), 0);

        Field template = JdbcMetadataRepository.class.getDeclaredField("jdbcTemplate");
        template.setAccessible(true);
        assertEquals(1, installed);
        assertTrue(template.get(repository) instanceof HintingNamedParameterJdbcTemplate);
    }

    @Test
    void theRepositoryBehindTheCachingAndRetryDecoratorsGetsTheHintingTemplate() throws ReflectiveOperationException {
        SqlMetadataRepository repository = new SqlMetadataRepository(new JdbcTemplate(), new DatabaseProperties());
        AlfrescoMetadataRepository retrying = RetryProxyFactory.createRetryProxy(
                new MetadataRepositoryTransactionDecorator(repository, new TransactionTemplate()), AlfrescoMetadataRepository.class,
                new ExponentialBackOff());
        AlfrescoMetadataRepository bean = new MetadataRepositoryCachingDecorator(retrying, new DatabaseProperties());

        int installed = NodePageHintConfiguration.install(bean, Collections.newSetFromMap(new IdentityHashMap<>()), 0);

        Field template = JdbcMetadataRepository.class.getDeclaredField("jdbcTemplate");
        template.setAccessible(true);
        assertEquals(1, installed);
        assertTrue(template.get(repository) instanceof HintingNamedParameterJdbcTemplate);
    }
}
