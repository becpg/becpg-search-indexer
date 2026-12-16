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
