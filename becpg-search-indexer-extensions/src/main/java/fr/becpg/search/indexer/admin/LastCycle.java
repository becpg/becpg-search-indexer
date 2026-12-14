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
 * Outcome of the most recent {@code reindexByDate} window, as recorded in the watermark document.
 *
 * @param status the batch status (COMPLETED, FAILED...)
 * @param fromEpochMs the window start
 * @param toEpochMs the window end
 * @param readCount the nodes read
 * @param writeCount the nodes written
 * @param skipCount the nodes skipped after errors
 * @param filterCount the nodes filtered out
 * @param updatedAt when the watermark was written (ISO-8601)
 */
public record LastCycle(String status, long fromEpochMs, long toEpochMs, long readCount, long writeCount,
        long skipCount, long filterCount, String updatedAt) {

    /** Batch status of a successful window. */
    public static final String COMPLETED = "COMPLETED";

    /**
     * Copies the last run fields of a watermark.
     *
     * @param watermark the watermark document
     * @return the last cycle
     */
    public static LastCycle of(IndexerWatermark watermark) {
        return new LastCycle(watermark.getLastRunStatus(), watermark.getLastRunFromTimeEpochMs(),
                watermark.getLastRunToTimeEpochMs(), watermark.getLastRunReadCount(), watermark.getLastRunWriteCount(),
                watermark.getLastRunSkipCount(), watermark.getLastRunFilterCount(), watermark.getUpdatedAt());
    }

    /**
     * Tells whether the window failed.
     *
     * @return {@code true} when a status is set and is not COMPLETED
     */
    public boolean failed() {
        return status != null && !COMPLETED.equals(status);
    }
}
