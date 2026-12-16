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

import java.util.List;

import org.alfresco.elasticsearch.shared.ElasticsearchConstants;
import org.alfresco.indexing.shared.opensearch.ElasticsearchContentModifyPort;
import org.alfresco.indexing.shared.opensearch.command.ContentClearCmd;
import org.alfresco.indexing.shared.opensearch.command.ContentIndexCmd;

/**
 * Decorates the upstream content port to report the texts actually indexed to the {@link WriteOutcomeTracker}.
 * <p>
 * The upstream content writer swallows transform failures (it only logs them, and leaves the retry to the next window overlap), so a successful text update is the only proof that the content of a node is indexed.
 */
public class TrackingContentModifyPort implements ElasticsearchContentModifyPort {

    private final ElasticsearchContentModifyPort delegate;
    private final WriteOutcomeTracker outcomes;

    /**
     * @param delegate the upstream content port
     * @param outcomes the per node outcomes
     */
    public TrackingContentModifyPort(ElasticsearchContentModifyPort delegate, WriteOutcomeTracker outcomes) {
        this.delegate = delegate;
        this.outcomes = outcomes;
    }

    @Override
    public void upsertContent(ContentIndexCmd contentIndexCmd) {
        delegate.upsertContent(contentIndexCmd);
        if (contentIndexCmd.scriptType() == ElasticsearchConstants.ScriptType.TEXT_SCRIPT) {
            outcomes.recordContentIndexed(contentIndexCmd.id());
        }
    }

    @Override
    public void clearContents(List<ContentClearCmd> clears) {
        delegate.clearContents(clears);
    }
}
