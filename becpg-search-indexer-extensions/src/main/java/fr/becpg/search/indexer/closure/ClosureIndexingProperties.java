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
package fr.becpg.search.indexer.closure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the pre-computed closures ({@code becpg.closure.*}): where-used, collections and specifications written on the entity documents.
 */
@ConfigurationProperties(prefix = ClosureIndexingProperties.PREFIX)
public class ClosureIndexingProperties {

    /** Property prefix of the closure settings. */
    public static final String PREFIX = "becpg.closure";

    private static final int DEFAULT_CASCADE_LIMIT = 10_000;

    private boolean enabled;
    private int cascadeLimit = DEFAULT_CASCADE_LIMIT;

    /**
     * @return whether the closure fields are written
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * @param enabled whether the closure fields are written
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * @return the maximum number of entities a cycle updates because something they use or reference changed
     */
    public int getCascadeLimit() {
        return cascadeLimit;
    }

    /**
     * @param cascadeLimit the maximum number of entities a cycle updates because something they use or reference changed
     */
    public void setCascadeLimit(int cascadeLimit) {
        this.cascadeLimit = cascadeLimit;
    }
}
