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

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.OptionalLong;
import java.util.function.LongPredicate;

/**
 * Pending {@code /await} requests, with a capacity cap. Thread-safe: every public method is synchronized.
 * <p>
 * A waiter is satisfied once the watermark is strictly after its commit time plus a safety margin that absorbs the clock skew between the repository and the indexer, and also after the time the request arrived. The watermark is the start of the cycle that produced it, on the indexer clock: Alfresco stamps {@code commit_time_ms} before the database commit, so a window ending after the commit time may still have been read before the transaction was visible, whereas a cycle that started after the request, itself sent after the caller's commit, is guaranteed to see it. When an ACL tracker runs, its watermark must also be past the commit time plus the margin, so permission changes are covered too.
 *
 * @param <T> the handle used to answer the request
 */
public class AwaitRegistry<T> {

    private final int capacity;
    private final List<Waiter<T>> waiters = new ArrayList<>();

    /**
     * Creates a registry.
     *
     * @param capacity the maximum number of pending waiters
     */
    public AwaitRegistry(int capacity) {
        this.capacity = capacity;
    }

    /**
     * Adds a waiter unless the registry is full.
     *
     * @param waiter the waiter
     * @return {@code false} when the capacity is reached
     */
    public synchronized boolean tryRegister(Waiter<T> waiter) {
        if (waiters.size() >= capacity) {
            return false;
        }
        waiters.add(waiter);
        return true;
    }

    /**
     * Removes a waiter, typically once its request completed.
     *
     * @param waiter the waiter
     */
    public synchronized void remove(Waiter<T> waiter) {
        waiters.removeIf(candidate -> candidate == waiter);
    }

    /**
     * Returns the number of pending waiters.
     *
     * @return the count
     */
    public synchronized int size() {
        return waiters.size();
    }

    /**
     * Removes and returns the waiters the watermark satisfies and those whose deadline passed.
     *
     * @param watermark the current watermark, empty when it could not be read
     * @param nowMs the current time
     * @param marginMs the safety margin added to each commit time
     * @return the satisfied and expired waiters
     */
    public synchronized Resolution<T> resolve(OptionalLong watermark, long nowMs, long marginMs) {
        return resolve(Progress.of(watermark), nowMs, marginMs);
    }

    /**
     * Removes and returns the waiters the indexing progress satisfies and those whose deadline passed.
     *
     * @param progress the current watermark and ACL tracker progress
     * @param nowMs the current time
     * @param marginMs the safety margin added to each commit time
     * @return the satisfied and expired waiters
     */
    public synchronized Resolution<T> resolve(Progress progress, long nowMs, long marginMs) {
        List<Waiter<T>> satisfied = new ArrayList<>();
        List<Waiter<T>> expired = new ArrayList<>();
        Iterator<Waiter<T>> iterator = waiters.iterator();
        while (iterator.hasNext()) {
            Waiter<T> waiter = iterator.next();
            if (progress.covers(waiter, marginMs)) {
                satisfied.add(waiter);
                iterator.remove();
            } else if (nowMs >= waiter.deadlineMs()) {
                expired.add(waiter);
                iterator.remove();
            }
        }
        return new Resolution<>(satisfied, expired);
    }

    /**
     * Tells whether a pending waiter needs a cycle started after the last cycle request: a cycle started now would cover it, and the last request was made before it could.
     *
     * @param lastRequestMs when a cycle was last requested
     * @param nowMs the current time
     * @param marginMs the safety margin added to each commit time
     * @return {@code true} when a cycle should be requested now
     */
    public synchronized boolean needsCycle(long lastRequestMs, long nowMs, long marginMs) {
        for (Waiter<T> waiter : waiters) {
            long coveredAfter = waiter.coveredAfter(marginMs);
            if (coveredAfter < nowMs && lastRequestMs <= coveredAfter) {
                return true;
            }
        }
        return false;
    }

    /**
     * One pending request.
     *
     * @param commitTime the repository commit time to wait for, in epoch milliseconds
     * @param registeredAtMs when the request arrived
     * @param deadlineMs when the request times out
     * @param handle the handle used to answer
     * @param <T> the handle type
     */
    public record Waiter<T>(long commitTime, long registeredAtMs, long deadlineMs, T handle) {

        /**
         * Tells whether the watermark covers this commit time.
         *
         * @param watermark the watermark
         * @param marginMs the safety margin
         * @return {@code true} once the watermark is after the commit time plus the margin and after the request arrived
         */
        public boolean isSatisfiedBy(long watermark, long marginMs) {
            return watermark > coveredAfter(marginMs);
        }

        /**
         * @param marginMs the safety margin
         * @return the time after which a watermark covers this commit time; a cycle started later produces one
         */
        public long coveredAfter(long marginMs) {
            return Math.max(commitTime + marginMs, registeredAtMs);
        }
    }

    /**
     * How far the indexing went.
     *
     * @param watermark the watermark of the node transactions, empty when it could not be read
     * @param aclCaughtUpTo tells whether the ACL changes committed before a time are indexed
     */
    public record Progress(OptionalLong watermark, LongPredicate aclCaughtUpTo) {

        /**
         * @param watermark the watermark of the node transactions
         * @return the progress of an indexer without ACL tracker
         */
        public static Progress of(OptionalLong watermark) {
            return new Progress(watermark, epochMs -> true);
        }

        /**
         * @param waiter a pending request
         * @param marginMs the safety margin
         * @return whether both the node transactions and the ACL changes of the waiter are indexed
         */
        public boolean covers(Waiter<?> waiter, long marginMs) {
            return watermark.isPresent() && waiter.isSatisfiedBy(watermark.getAsLong(), marginMs)
                    && aclCaughtUpTo.test(waiter.commitTime() + marginMs);
        }
    }

    /**
     * Outcome of {@link #resolve}.
     *
     * @param satisfied the waiters to answer as indexed
     * @param expired the waiters to answer as timed out
     * @param <T> the handle type
     */
    public record Resolution<T>(List<Waiter<T>> satisfied, List<Waiter<T>> expired) {
    }
}
