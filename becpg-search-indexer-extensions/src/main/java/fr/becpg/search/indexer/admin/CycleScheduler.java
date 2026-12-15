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
package fr.becpg.search.indexer.admin;

/**
 * The thread of the continuous indexing and its cycle, as seen by {@link CoalescingCycleTrigger}.
 */
public interface CycleScheduler {

    /**
     * Tells whether the continuous indexing is running (not paused nor stopped).
     *
     * @return {@code true} while cycles may run
     */
    boolean isActive();

    /**
     * Queues a task on the thread that runs the scheduled cycles, so that it never runs concurrently with one.
     *
     * @param task the task
     * @throws java.util.concurrent.RejectedExecutionException when the thread is shut down
     */
    void submit(Runnable task);

    /**
     * Runs one cycle, with the failure handling and backoff of the scheduled cycles. Must be called from a task given to {@link #submit}.
     */
    void runCycle();
}
