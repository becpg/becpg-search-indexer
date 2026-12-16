/*-
 * #%L
 * beCPG Search Indexer :: Extensions
 * %%
 * Copyright (C) 2026 beCPG
 * %%
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Lesser Public License for more details.
 * 
 * You should have received a copy of the GNU General Lesser Public
 * License along with this program.  If not, see
 * <http://www.gnu.org/licenses/lgpl-3.0.html>.
 * #L%
 */
package fr.becpg.search.indexer.filter;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import org.alfresco.elasticsearch.shared.ElasticsearchConstants;
import org.alfresco.indexing.shared.opensearch.ElasticsearchContentModifyPort;
import org.alfresco.indexing.shared.opensearch.command.ContentIndexCmd;
import org.alfresco.reindexing.writers.BulkItemFailureListener;
import org.alfresco.reindexing.writers.MergedBulkItemFailureListener;
import org.alfresco.reindexing.writers.PathBulkItemFailureListener;

class WriteOutcomePostProcessorTest {

    private static final String UUID = "uuid-1";
    private static final String TYPE = "mapper_parsing_exception";
    private static final String REASON = "refused";

    private final WriteOutcomeTracker tracker = new WriteOutcomeTracker(100);
    private final WriteOutcomePostProcessor postProcessor = new WriteOutcomePostProcessor(provider());

    @Test
    void reportsMetadataFailuresAndStillCallsTheDeadLetterListener() {
        BulkItemFailureListener delegate = mock(BulkItemFailureListener.class);

        BulkItemFailureListener wrapped = (BulkItemFailureListener) postProcessor.postProcessAfterInitialization(delegate, "dlq");
        wrapped.onBulkItemFailure(1L, UUID, 5L, TYPE, REASON);

        verify(delegate).onBulkItemFailure(1L, UUID, 5L, TYPE, REASON);
        assertFalse(tracker.consume(new WriteOutcomeTracker.WrittenNode(1L, UUID, false)));
    }

    @Test
    void reportsPathFailures() {
        PathBulkItemFailureListener delegate = mock(PathBulkItemFailureListener.class);

        PathBulkItemFailureListener wrapped = (PathBulkItemFailureListener) postProcessor.postProcessAfterInitialization(delegate, "dlq");
        wrapped.onPathBulkItemFailure(1L, UUID, 5L, TYPE, REASON);

        verify(delegate).onPathBulkItemFailure(1L, UUID, 5L, TYPE, REASON);
        assertFalse(tracker.consume(new WriteOutcomeTracker.WrittenNode(1L, UUID, false)));
    }

    @Test
    void reportsMergedFailures() {
        MergedBulkItemFailureListener delegate = mock(MergedBulkItemFailureListener.class);

        MergedBulkItemFailureListener wrapped = (MergedBulkItemFailureListener) postProcessor.postProcessAfterInitialization(delegate, "dlq");
        wrapped.onMergedBulkItemFailure(1L, UUID, 5L, TYPE, REASON);

        verify(delegate).onMergedBulkItemFailure(1L, UUID, 5L, TYPE, REASON);
        assertFalse(tracker.consume(new WriteOutcomeTracker.WrittenNode(1L, UUID, false)));
    }

    @Test
    void reportsIndexedTextsOnly() {
        ElasticsearchContentModifyPort port = mock(ElasticsearchContentModifyPort.class);
        ElasticsearchContentModifyPort wrapped = (ElasticsearchContentModifyPort) postProcessor.postProcessAfterInitialization(port, "port");

        wrapped.upsertContent(ContentIndexCmd.withTextScript(UUID, 5L, "text"));

        assertInstanceOf(TrackingContentModifyPort.class, wrapped);
        verify(port).upsertContent(ContentIndexCmd.withTextScript(UUID, 5L, "text"));
        assertTrue(tracker.consume(new WriteOutcomeTracker.WrittenNode(1L, UUID, true)));
    }

    @Test
    void doesNotReportATransformFailureAsIndexedText() {
        ElasticsearchContentModifyPort port = mock(ElasticsearchContentModifyPort.class);
        ElasticsearchContentModifyPort wrapped = (ElasticsearchContentModifyPort) postProcessor.postProcessAfterInitialization(port, "port");

        wrapped.upsertContent(new ContentIndexCmd(UUID, 5L, ElasticsearchConstants.ScriptType.EXCEPTION_SCRIPT, null,
                "FAILED", REASON));

        assertFalse(tracker.consume(new WriteOutcomeTracker.WrittenNode(1L, UUID, true)));
    }

    @Test
    void leavesOtherBeansAlone() {
        Object bean = new Object();

        assertSame(bean, postProcessor.postProcessAfterInitialization(bean, "other"));
    }

    @SuppressWarnings("unchecked")
    private ObjectProvider<WriteOutcomeTracker> provider() {
        ObjectProvider<WriteOutcomeTracker> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(tracker);
        return provider;
    }
}
