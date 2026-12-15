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

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds the {@link CellStatus} of the instances of a {@link InstanceDirectory}: the status collected by each running instance, and a placeholder carrying the life cycle state and the start error of the others, so that becpg-monitors sees an instance that does not run instead of losing it.
 */
public class InstanceStatusCollector {

    private static final String LIFECYCLE_SOURCE = "instance: ";

    private final InstanceDirectory directory;
    private final Clock clock;

    /**
     * @param directory the instances
     * @param clock the clock
     */
    public InstanceStatusCollector(InstanceDirectory directory, Clock clock) {
        this.directory = directory;
        this.clock = clock;
    }

    /**
     * @return the status of every instance, in registry order
     */
    public CellStatus cellStatus() {
        List<InstanceStatus> statuses = new ArrayList<>();
        for (InstanceSummary summary : directory.list().instances()) {
            statuses.addAll(statusesOf(summary));
        }
        return new CellStatus(clock.instant().toString(), statuses);
    }

    /**
     * @param summary an instance
     * @return its status alone
     */
    public CellStatus instanceStatus(InstanceSummary summary) {
        return new CellStatus(clock.instant().toString(), statusesOf(summary));
    }

    private List<InstanceStatus> statusesOf(InstanceSummary summary) {
        return directory.running(summary.id())
                .map(services -> services.status().currentStatus().instances())
                .orElseGet(() -> List.of(placeholder(summary, clock.instant())));
    }

    /**
     * @param summary an instance that does not run
     * @param now the current time
     * @return a status with its life cycle state and its start error
     */
    static InstanceStatus placeholder(InstanceSummary summary, Instant now) {
        InstanceMetrics metrics = new InstanceMetrics();
        metrics.setState(summary.state().toLowerCase(Locale.ROOT));
        if (summary.lastError() != null) {
            metrics.addError(LIFECYCLE_SOURCE + summary.lastError());
        }
        return StatusAssembler.assemble(summary.id(), metrics, now);
    }
}
