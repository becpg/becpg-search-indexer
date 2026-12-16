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
