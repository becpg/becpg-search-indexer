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
 * Derives the state shown for an instance from the scheduler, its liveness monitor and the admin job.
 */
public final class IndexerStateResolver {

    /** The scheduler runs and makes progress. */
    public static final String RUNNING = "running";

    /** The scheduler was stopped (operator pause, or auto start disabled). */
    public static final String PAUSED = "paused";

    /** The scheduler was stopped but a window it started still runs: the upstream catch-up loop ends on its own. */
    public static final String PAUSING = "pausing";

    /** An admin job (reindex-from, replay-dlq) is running. */
    public static final String REINDEXING = "reindexing";

    /** Several cycles in a row failed. */
    public static final String FAILING = "failing";

    /** No sign of life within the stuck threshold. */
    public static final String STUCK = "stuck";

    /** No cycle has started yet. */
    public static final String STARTING = "starting";

    /** The application runs a one-shot job: there is no continuous scheduler. */
    public static final String ONE_SHOT = "one-shot";

    /** The state could not be determined. */
    public static final String UNKNOWN = "unknown";

    private static final String MONITOR_PROGRESSING = "progressing";

    private IndexerStateResolver() {
    }

    /**
     * Resolves the state.
     *
     * @param scheduler what is known of the continuous scheduler
     * @param adminJobRunning whether an admin job is running
     * @return one of the state constants of this class
     */
    public static String resolve(SchedulerView scheduler, boolean adminJobRunning) {
        if (adminJobRunning) {
            return REINDEXING;
        }
        if (!scheduler.present()) {
            return ONE_SHOT;
        }
        if (!scheduler.running()) {
            return scheduler.windowInFlight() ? PAUSING : PAUSED;
        }
        return fromMonitor(scheduler.monitorState());
    }

    private static String fromMonitor(String monitorState) {
        if (monitorState == null || MONITOR_PROGRESSING.equals(monitorState)) {
            return RUNNING;
        }
        return switch (monitorState) {
            case FAILING, STUCK, STARTING -> monitorState;
            default -> UNKNOWN;
        };
    }

    /**
     * What the admin API can see of the continuous scheduler.
     *
     * @param present whether the scheduler bean exists
     * @param running whether it is started
     * @param monitorState the {@code state} detail of its health indicator, or {@code null}
     * @param windowInFlight whether a {@code reindexByDate} execution is still running
     */
    public record SchedulerView(boolean present, boolean running, String monitorState, boolean windowInFlight) {

        /**
         * A view with no window in flight.
         *
         * @param present whether the scheduler bean exists
         * @param running whether it is started
         * @param monitorState the {@code state} detail of its health indicator, or {@code null}
         */
        public SchedulerView(boolean present, boolean running, String monitorState) {
            this(present, running, monitorState, false);
        }
    }
}
