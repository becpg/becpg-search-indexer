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

import java.io.IOException;
import java.util.Map;

import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch.cat.plugins.PluginsRecord;
import org.opensearch.client.opensearch.indices.GetIndicesSettingsRequest;
import org.opensearch.client.opensearch.indices.IndexSettings;
import org.opensearch.client.opensearch.indices.IndexState;

/**
 * {@link KnnSupportProbe} on the {@link OpenSearchClient} the upstream indexer configures.
 * <p>
 * {@code index.knn} is a static setting: the repository creates the content index, so the setting must come from an index
 * template applied at creation (see {@code becpg/docs/vectors.md}). The settings are read filtered on that name, because
 * the typed client cannot read back the analysers of the Alfresco index.
 */
public class OpenSearchKnnSupportProbe implements KnnSupportProbe {

    static final String KNN_PLUGIN = "opensearch-knn";

    private static final String KNN_SETTING = "index.knn";

    private final OpenSearchClient client;

    /**
     * @param client the client configured by the upstream indexer
     */
    public OpenSearchKnnSupportProbe(OpenSearchClient client) {
        this.client = client;
    }

    @Override
    public boolean isKnnPluginInstalled() throws IOException {
        for (PluginsRecord plugin : client.cat().plugins().valueBody()) {
            if (KNN_PLUGIN.equals(plugin.component())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isKnnIndex(String index) throws IOException {
        GetIndicesSettingsRequest request = GetIndicesSettingsRequest.of(builder -> builder.index(index).name(KNN_SETTING));
        Map<String, IndexState> states = client.indices().getSettings(request).result();
        if (states.isEmpty()) {
            return false;
        }
        for (IndexState state : states.values()) {
            if (!isKnnEnabled(state.settings())) {
                return false;
            }
        }
        return true;
    }

    /**
     * @param settings the settings of one index, filtered on {@code index.knn}
     * @return whether {@code index.knn} is true
     */
    static boolean isKnnEnabled(IndexSettings settings) {
        if (settings == null) {
            return false;
        }
        if (Boolean.TRUE.equals(settings.knn())) {
            return true;
        }
        return settings.index() != null && Boolean.TRUE.equals(settings.index().knn());
    }
}
