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
package fr.becpg.search.indexer.filter;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the beCPG node filters ({@code becpg.indexing.*}).
 * <ul>
 * <li>{@code dedup.enabled}, {@code dedup.max-entries}: drop the nodes already written with the same commit time, remembering at most that many nodes.</li>
 * </ul>
 */
@ConfigurationProperties(prefix = IndexingFilterProperties.PREFIX)
public class IndexingFilterProperties {

    /** Property prefix of the node filter settings. */
    public static final String PREFIX = "becpg.indexing";

    private static final int DEFAULT_MAX_ENTRIES = 200_000;

    private final Dedup dedup = new Dedup();

    public Dedup getDedup() {
        return dedup;
    }

    /**
     * Settings of the write deduplication.
     */
    public static class Dedup {

        private boolean enabled = true;
        private int maxEntries = DEFAULT_MAX_ENTRIES;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getMaxEntries() {
            return maxEntries;
        }

        public void setMaxEntries(int maxEntries) {
            this.maxEntries = maxEntries;
        }
    }
}
