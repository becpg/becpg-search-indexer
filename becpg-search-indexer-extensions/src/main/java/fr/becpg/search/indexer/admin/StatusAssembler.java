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

import java.time.Instant;
import java.util.List;

/**
 * Turns the raw {@link InstanceMetrics} into the {@link InstanceStatus} served to becpg-monitors and the UI.
 */
public final class StatusAssembler {

    private static final String SECONDS_SUFFIX = " s";
    private static final double BYTES_PER_GB = 1024d * 1024d * 1024d;
    private static final double GB_ROUNDING = 1000d;
    private static final long MILLIS_PER_SECOND = 1000L;
    private static final String FAILED_CYCLE_MESSAGE = "Last cycle ended with status ";
    private static final String FAILED_JOB_MESSAGE = "Admin job failed: ";

    private StatusAssembler() {
    }

    /**
     * Computes the lag between the newest repository transaction and the watermark.
     *
     * @param watermarkEpochMs the watermark, or {@code null}
     * @param dbMaxCommitTimeMs the newest commit time, or {@code null}
     * @return the lag in whole seconds (never negative), or {@code null} when either input is missing
     */
    public static Long lagSeconds(Long watermarkEpochMs, Long dbMaxCommitTimeMs) {
        if (watermarkEpochMs == null || dbMaxCommitTimeMs == null) {
            return null;
        }
        return Math.max(0L, dbMaxCommitTimeMs - watermarkEpochMs) / MILLIS_PER_SECOND;
    }

    /**
     * Builds the instance status.
     *
     * @param instanceId the instance id
     * @param metrics the collected figures
     * @param checkedAt when they were collected
     * @return the status
     */
    public static InstanceStatus assemble(String instanceId, InstanceMetrics metrics, Instant checkedAt) {
        Long watermarkMs = watermarkOf(metrics);
        Long lag = lagSeconds(watermarkMs, metrics.getDbMaxCommitTimeMs());
        LastCycle lastCycle = metrics.getWatermark() == null ? null : LastCycle.of(metrics.getWatermark());
        List<String> errors = List.copyOf(metrics.getErrors());
        return new InstanceStatus(instanceId, metrics.getState(), checkedAt.toString(), watermarkMs,
                isoOf(watermarkMs), metrics.getDbMaxCommitTimeMs(), lag, formatSeconds(lag),
                metrics.getTransactionsRemaining(), formatSeconds(metrics.getEstimatedCatchUpSeconds()),
                metrics.getEstimatedCatchUpSeconds(), lastCycle, metrics.getDeadLetterSize(),
                metrics.getDeadLetterSize(), metrics.getNodesInIndex(), metrics.getStoreSizeBytes(),
                gigabytesOf(metrics.getStoreSizeBytes()), metrics.getClusterHealth(), null, metrics.getAclLagSeconds(), metrics.getEmbeddingBacklog(),
                metrics.getAdminJob(), lastErrorOf(errors, lastCycle, metrics.getAdminJob()), errors);
    }

    /**
     * Picks the error worth showing first: a probe failure, then a failed window, then a failed admin job.
     *
     * @param errors the probe failures
     * @param lastCycle the last window, or {@code null}
     * @param adminJob the last admin job, or {@code null}
     * @return the message, or {@code null} when everything is fine
     */
    static String lastErrorOf(List<String> errors, LastCycle lastCycle, AdminJobState adminJob) {
        if (!errors.isEmpty()) {
            return errors.get(0);
        }
        if (lastCycle != null && lastCycle.failed()) {
            return FAILED_CYCLE_MESSAGE + lastCycle.status();
        }
        if (adminJob != null && AdminJobState.FAILED.equals(adminJob.status())) {
            return FAILED_JOB_MESSAGE + adminJob.message();
        }
        return null;
    }

    static String formatSeconds(Long seconds) {
        return seconds == null ? null : seconds + SECONDS_SUFFIX;
    }

    static Double gigabytesOf(Long bytes) {
        if (bytes == null) {
            return null;
        }
        return Math.round(bytes / BYTES_PER_GB * GB_ROUNDING) / GB_ROUNDING;
    }

    private static Long watermarkOf(InstanceMetrics metrics) {
        IndexerWatermark watermark = metrics.getWatermark();
        if (watermark == null || watermark.getLastSuccessfulToTimeEpochMs() <= 0) {
            return null;
        }
        return watermark.getLastSuccessfulToTimeEpochMs();
    }

    private static String isoOf(Long epochMs) {
        return epochMs == null ? null : Instant.ofEpochMilli(epochMs).toString();
    }
}
