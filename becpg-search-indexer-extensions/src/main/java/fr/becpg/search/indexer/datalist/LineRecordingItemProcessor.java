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

import org.springframework.batch.infrastructure.item.ItemProcessor;

import org.alfresco.database.connector.model.AlfrescoNode;
import org.alfresco.reindexing.model.ReindexingEvent;

/**
 * Records the data list lines read by a step, then hands every node to the processor chain, filters included.
 */
public class LineRecordingItemProcessor implements ItemProcessor<AlfrescoNode, ReindexingEvent> {

    private final ChangedLineRecorder recorder;
    private final ItemProcessor<AlfrescoNode, ReindexingEvent> delegate;

    /**
     * @param recorder the changed line recorder
     * @param delegate the processor chain, beCPG node filters first
     */
    public LineRecordingItemProcessor(ChangedLineRecorder recorder, ItemProcessor<AlfrescoNode, ReindexingEvent> delegate) {
        this.recorder = recorder;
        this.delegate = delegate;
    }

    @Override
    public ReindexingEvent process(AlfrescoNode node) throws Exception {
        recorder.record(node);
        return delegate.process(node);
    }
}
