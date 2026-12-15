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
package fr.becpg.search.indexer.namespace;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The namespaces of every content model of the repository, kept up to date incrementally: each refresh sends the known models with their checksums and reads again only the new and changed ones. Thread-safe.
 */
public class RepositoryNamespaceCatalog {

    /** Sent for a model whose checksum the repository did not give: it is then reported as changed and read again. */
    private static final long UNKNOWN_CHECKSUM = 0L;

    private final RepositoryModelClient client;
    private final Map<String, ModelEntry> models = new LinkedHashMap<>();

    /**
     * @param client the repository model API
     */
    public RepositoryNamespaceCatalog(RepositoryModelClient client) {
        this.client = client;
    }

    /**
     * Applies the changes of the repository models since the last refresh. A model that fails to load is not recorded, so the next refresh reads it again.
     *
     * @return whether a model was added, changed or removed
     * @throws IOException when the repository cannot be read
     */
    public synchronized boolean refresh() throws IOException {
        List<ModelDiff> diffs = client.modelsDiff(knownChecksums());
        boolean changed = false;
        for (ModelDiff diff : diffs) {
            if (diff.isRemoved()) {
                changed |= models.remove(diff.name()) != null;
            } else if (diff.needsFetch()) {
                models.put(diff.name(), new ModelEntry(diff.newChecksum() == null ? UNKNOWN_CHECKSUM : diff.newChecksum(),
                        ModelNamespaceParser.namespacesOf(client.modelXml(diff.name()))));
                changed = true;
            }
        }
        return changed;
    }

    /**
     * @return the namespaces of every known model, URI to prefix
     */
    public synchronized Map<String, String> prefixesByUri() {
        Map<String, String> prefixes = new HashMap<>();
        for (ModelEntry model : models.values()) {
            prefixes.putAll(model.namespaces());
        }
        return prefixes;
    }

    /**
     * @return the number of models read
     */
    public synchronized int modelCount() {
        return models.size();
    }

    private Map<String, Long> knownChecksums() {
        Map<String, Long> checksums = new LinkedHashMap<>();
        for (Map.Entry<String, ModelEntry> model : models.entrySet()) {
            checksums.put(model.getKey(), model.getValue().checksum());
        }
        return checksums;
    }

    /**
     * A model read from the repository.
     *
     * @param checksum its checksum
     * @param namespaces the namespaces it defines, URI to prefix
     */
    private record ModelEntry(long checksum, Map<String, String> namespaces) {
    }
}
