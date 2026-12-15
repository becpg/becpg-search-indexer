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
package fr.becpg.search.indexer.multiinstance;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import fr.becpg.search.indexer.admin.InstanceDirectory;
import fr.becpg.search.indexer.admin.InstanceList;
import fr.becpg.search.indexer.admin.InstanceServices;
import fr.becpg.search.indexer.admin.InstanceSummary;

/**
 * The instances of the multi-instance parent, as seen by the admin API: every registry entry, and the admin beans of the running children.
 * <p>
 * The default instance, behind the endpoints without instance id, is {@code becpg.indexer.multi-instance.default-instance} when set, otherwise the only instance when the registry has exactly one.
 */
public class MultiInstanceDirectory implements InstanceDirectory {

    private final InstanceLifecycleManager lifecycleManager;
    private final InstanceRegistryLoader registryLoader;
    private final String configuredDefault;

    /**
     * @param lifecycleManager the children
     * @param registryLoader the registry health
     * @param configuredDefault the configured default instance, blank for none
     */
    public MultiInstanceDirectory(InstanceLifecycleManager lifecycleManager, InstanceRegistryLoader registryLoader,
            String configuredDefault) {
        this.lifecycleManager = lifecycleManager;
        this.registryLoader = registryLoader;
        this.configuredDefault = configuredDefault == null ? "" : configuredDefault.trim();
    }

    @Override
    public InstanceList list() {
        List<InstanceSummary> summaries = new ArrayList<>();
        for (InstanceView view : lifecycleManager.instances()) {
            summaries.add(summaryOf(view));
        }
        InstanceRegistryLoader.RegistryStatus status = registryLoader.status();
        InstanceList.RegistryHealth health = new InstanceList.RegistryHealth(status.loadedAt(), status.lastError(),
                status.rejections());
        return new InstanceList(defaultInstanceId().orElse(null), summaries, health);
    }

    @Override
    public Optional<InstanceSummary> summary(String id) {
        return lifecycleManager.instance(id).map(MultiInstanceDirectory::summaryOf);
    }

    @Override
    public Optional<InstanceServices> running(String id) {
        return lifecycleManager.running(id).flatMap(instance -> instance.bean(InstanceServices.class));
    }

    @Override
    public Optional<String> defaultInstanceId() {
        if (!configuredDefault.isEmpty()) {
            return Optional.of(configuredDefault);
        }
        List<InstanceView> instances = lifecycleManager.instances();
        return instances.size() == 1 ? Optional.of(instances.get(0).id()) : Optional.empty();
    }

    private static InstanceSummary summaryOf(InstanceView view) {
        return new InstanceSummary(view.id(), view.state().name(), view.contentIndex(), view.repositoryUrl(), view.lastError(),
                view.failedStarts(), view.nextRetryAt());
    }
}
