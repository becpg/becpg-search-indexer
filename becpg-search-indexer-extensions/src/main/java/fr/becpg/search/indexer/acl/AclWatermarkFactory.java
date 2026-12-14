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
package fr.becpg.search.indexer.acl;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

import fr.becpg.search.indexer.acl.AclWatermark.ProcessedChangeSet;

/**
 * Derives the next watermark document from the previous one and a run result.
 */
public class AclWatermarkFactory {

    private final long overlapMs;
    private final int maxRememberedChangeSets;

    /**
     * @param overlap overlap of the windows: processed change sets older than the next window are dropped
     * @param maxRememberedChangeSets cap of the remembered change sets; the oldest are dropped first and
     *        would only be processed once more
     */
    public AclWatermarkFactory(Duration overlap, int maxRememberedChangeSets) {
        this.overlapMs = overlap.toMillis();
        this.maxRememberedChangeSets = Math.max(0, maxRememberedChangeSets);
    }

    /**
     * @param watermark the stored watermark, if any
     * @return end of the last successful window, empty when the tracker never completed a window
     */
    public static OptionalLong lastSuccessfulTo(Optional<AclWatermark> watermark) {
        long to = watermark.map(AclWatermark::getLastSuccessfulToTimeEpochMs).orElse(0L);
        return to > 0 ? OptionalLong.of(to) : OptionalLong.empty();
    }

    /**
     * @param watermark the stored watermark, if any
     * @return ids of the change sets the next run must skip
     */
    public static Set<Long> processedChangeSetIds(Optional<AclWatermark> watermark) {
        Set<Long> ids = new HashSet<>();
        watermark.ifPresent(stored -> stored.getProcessedChangeSets().forEach(changeSet -> ids.add(changeSet.getId())));
        return ids;
    }

    /**
     * Builds the watermark to store after a run. The anchor and the remembered change sets only move when
     * the run completed.
     *
     * @param previous the stored watermark, if any
     * @param run the window and outcome of the run
     * @return the new document
     */
    public AclWatermark next(Optional<AclWatermark> previous, AclRunRecord run) {
        AclWatermark next = new AclWatermark();
        copyLastSuccess(previous, next);
        copyLastRun(run, next);
        if (run.result().completed()) {
            next.setLastSuccessfulFromTimeEpochMs(run.window().fromEpochMs());
            next.setLastSuccessfulToTimeEpochMs(run.window().toEpochMs());
            next.setProcessedChangeSets(rememberChangeSets(previous, run));
        }
        next.setUpdatedAt(Instant.now().toString());
        return next;
    }

    private static void copyLastSuccess(Optional<AclWatermark> previous, AclWatermark next) {
        previous.ifPresent(stored -> {
            next.setLastSuccessfulFromTimeEpochMs(stored.getLastSuccessfulFromTimeEpochMs());
            next.setLastSuccessfulToTimeEpochMs(stored.getLastSuccessfulToTimeEpochMs());
            next.setProcessedChangeSets(new ArrayList<>(stored.getProcessedChangeSets()));
        });
    }

    private static void copyLastRun(AclRunRecord run, AclWatermark next) {
        next.setLastRunFromTimeEpochMs(run.window().fromEpochMs());
        next.setLastRunToTimeEpochMs(run.window().toEpochMs());
        next.setLastRunStatus(run.result().status().toString());
        next.setLastRunReadCount(run.result().readCount());
        next.setLastRunWriteCount(run.result().writeCount());
        next.setLastRunSkipCount(run.result().skipCount());
    }

    private List<ProcessedChangeSet> rememberChangeSets(Optional<AclWatermark> previous, AclRunRecord run) {
        long cutoff = run.window().toEpochMs() - overlapMs;
        Map<Long, ProcessedChangeSet> byId = new LinkedHashMap<>();
        previous.ifPresent(stored -> stored.getProcessedChangeSets().forEach(changeSet -> byId.put(changeSet.getId(), changeSet)));
        for (AclChangeSetRef visited : run.visitedChangeSets()) {
            byId.put(visited.id(), new ProcessedChangeSet(visited.id(), visited.commitTimeMs()));
        }
        List<ProcessedChangeSet> retained = new ArrayList<>(byId.size());
        for (ProcessedChangeSet changeSet : byId.values()) {
            if (changeSet.getCommitTimeMs() >= cutoff) {
                retained.add(changeSet);
            }
        }
        retained.sort(Comparator.comparingLong(ProcessedChangeSet::getCommitTimeMs).reversed());
        return new ArrayList<>(retained.subList(0, Math.min(retained.size(), maxRememberedChangeSets)));
    }

    /**
     * What a run did, as recorded in the watermark.
     *
     * @param window the scanned window
     * @param result the job outcome
     * @param visitedChangeSets change sets processed by the run
     */
    public record AclRunRecord(AclChangeWindow window, AclReindexRunResult result, List<AclChangeSetRef> visitedChangeSets) {
    }
}
