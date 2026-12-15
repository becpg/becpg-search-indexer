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

/**
 * Tells, for the step running on the current thread, whether written nodes are remembered and whether already written nodes are dropped.
 */
public interface DeduplicationScope {

    /**
     * Job parameter that forces every node of a run to be written, set by the admin {@code reindex-from} action.
     */
    String FORCE_REWRITE_PARAMETER = "becpg.forceRewrite";

    /**
     * Tells whether the current step writes whole documents that may be remembered as written.
     *
     * @return {@code true} in the time window step of the continuous indexing or of an admin reindex
     */
    boolean isRecording();

    /**
     * Tells whether nodes already written with the same commit time are dropped from the current step.
     *
     * @return {@code true} in the time window step, unless the run forces the rewrite
     */
    boolean isDeduplicating();
}
