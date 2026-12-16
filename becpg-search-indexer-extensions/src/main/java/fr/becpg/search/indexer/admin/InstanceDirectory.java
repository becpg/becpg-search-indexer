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

import java.util.Optional;

/**
 * The instances served by the admin API: one in the single-instance application, every registry entry in the multi-instance parent.
 */
public interface InstanceDirectory {

    /**
     * @return every instance, the default one and the registry health
     */
    InstanceList list();

    /**
     * @param id an instance id
     * @return its summary, or empty when the instance is unknown
     */
    Optional<InstanceSummary> summary(String id);

    /**
     * @param id an instance id
     * @return its admin services, or empty when it is unknown or not running
     */
    Optional<InstanceServices> running(String id);

    /**
     * @return the instance behind the endpoints without instance id, or empty when none can be chosen
     */
    Optional<String> defaultInstanceId();
}
