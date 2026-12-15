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

import java.util.List;

/**
 * Body of {@code GET /becpg/api/v1/instances}.
 *
 * @param defaultInstance the instance served by the endpoints without instance id, or {@code null} when there is none
 * @param instances every instance, in registry order
 * @param registry the health of the instance registry, {@code null} in single-instance mode
 */
public record InstanceList(String defaultInstance, List<InstanceSummary> instances, RegistryHealth registry) {

    /**
     * Health of the instance registry file.
     *
     * @param loadedAt when it was last read and validated (ISO-8601)
     * @param lastError why the current file is not applied, or {@code null}
     * @param rejections the entries of the applied file that were skipped (id and reason)
     */
    public record RegistryHealth(String loadedAt, String lastError, List<String> rejections) {
    }
}
