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
 * Result of an operator action, returned as JSON with {@code httpStatus} as the response status.
 *
 * @param httpStatus the HTTP status of the response
 * @param action the requested action
 * @param message a human readable outcome
 * @param job the admin job state after the action, or {@code null} when no job is involved
 */
public record ActionOutcome(int httpStatus, String action, String message, AdminJobState job) {

    /**
     * Builds an outcome that involves no admin job.
     *
     * @param httpStatus the HTTP status
     * @param action the requested action
     * @param message the outcome message
     * @return the outcome
     */
    public static ActionOutcome of(int httpStatus, String action, String message) {
        return new ActionOutcome(httpStatus, action, message, null);
    }
}
