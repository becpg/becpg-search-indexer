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
import java.util.Objects;
import java.util.Optional;

/**
 * The directory of the single-instance application: its own admin services, always running, which are also the default instance.
 */
public class SingleInstanceDirectory implements InstanceDirectory {

    private final InstanceServices services;
    private final InstanceSummary summary;

    /**
     * @param services the admin beans of the application
     * @param contentIndex the node index
     * @param repositoryUrl the repository base URL, or {@code null}
     */
    public SingleInstanceDirectory(InstanceServices services, String contentIndex, String repositoryUrl) {
        this.services = services;
        this.summary = new InstanceSummary(services.id(), InstanceSummary.RUNNING, contentIndex, repositoryUrl, null, 0, null);
    }

    @Override
    public InstanceList list() {
        return new InstanceList(services.id(), List.of(summary), null);
    }

    @Override
    public Optional<InstanceSummary> summary(String id) {
        return Objects.equals(services.id(), id) ? Optional.of(summary) : Optional.empty();
    }

    @Override
    public Optional<InstanceServices> running(String id) {
        return Objects.equals(services.id(), id) ? Optional.of(services) : Optional.empty();
    }

    @Override
    public Optional<String> defaultInstanceId() {
        return Optional.of(services.id());
    }
}
