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
package fr.becpg.search.indexer.embedding;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The bounded queue of the entity documents waiting for their vector, between the indexing step and the embedding worker.
 * <p>
 * A document already waiting is not queued twice, so an entity changed several times before the worker reaches it is
 * vectorised once. Back-pressure: when the queue is full, the indexing waits up to the offer timeout for room, then
 * leaves the remaining documents out (counted as dropped) rather than slowing the lexical indexing any further; a
 * dropped entity gets its vector with its next change. Once disabled (k-NN unavailable), the queue is emptied and refuses
 * everything. Thread-safe.
 */
public class EmbeddingQueue {

    private final int capacity;
    private final long offerTimeoutMs;
    private final Set<String> pending = new LinkedHashSet<>();
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition notEmpty = lock.newCondition();
    private final Condition notFull = lock.newCondition();
    private final AtomicLong dropped = new AtomicLong();
    private volatile boolean disabled;

    /**
     * @param capacity the maximum number of waiting documents
     * @param offerTimeoutMs how long an offer waits for room, 0 to never wait
     */
    public EmbeddingQueue(int capacity, long offerTimeoutMs) {
        this.capacity = Math.max(1, capacity);
        this.offerTimeoutMs = Math.max(0, offerTimeoutMs);
    }

    /**
     * Queues documents, waiting at most the offer timeout in all for room.
     *
     * @param documentIds the ids of the entity documents written
     * @return the number of documents left out because the queue stayed full or is disabled
     * @throws InterruptedException if the indexing thread is interrupted while waiting
     */
    public int offer(Collection<String> documentIds) throws InterruptedException {
        if (disabled) {
            return documentIds.size();
        }
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(offerTimeoutMs);
        int left = 0;
        lock.lockInterruptibly();
        try {
            for (String documentId : documentIds) {
                if (!pending.contains(documentId) && !awaitRoom(deadline)) {
                    left++;
                } else if (pending.add(documentId)) {
                    notEmpty.signal();
                }
            }
        } finally {
            lock.unlock();
        }
        dropped.addAndGet(left);
        return left;
    }

    /**
     * Queues documents, waiting as long as needed for room: for the backfill, which has no indexing to protect.
     *
     * @param documentIds the ids of the entity documents
     * @return the number of documents left out because the queue was disabled
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    public int offerWaiting(Collection<String> documentIds) throws InterruptedException {
        int left = 0;
        lock.lockInterruptibly();
        try {
            for (String documentId : documentIds) {
                while (pending.size() >= capacity && !disabled && !pending.contains(documentId)) {
                    notFull.await();
                }
                if (disabled) {
                    left++;
                } else if (pending.add(documentId)) {
                    notEmpty.signal();
                }
            }
        } finally {
            lock.unlock();
        }
        dropped.addAndGet(left);
        return left;
    }

    /**
     * Takes the oldest waiting documents, waiting up to the timeout for the first one.
     *
     * @param maxSize the maximum number of documents taken
     * @param timeoutMs how long to wait when the queue is empty
     * @return the documents taken, empty when none arrived in time
     * @throws InterruptedException if the worker is interrupted while waiting
     */
    public List<String> poll(int maxSize, long timeoutMs) throws InterruptedException {
        long remaining = TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        lock.lockInterruptibly();
        try {
            while (pending.isEmpty() && remaining > 0) {
                remaining = notEmpty.awaitNanos(remaining);
            }
            List<String> taken = new ArrayList<>(Math.min(maxSize, pending.size()));
            Iterator<String> iterator = pending.iterator();
            while (iterator.hasNext() && taken.size() < maxSize) {
                taken.add(iterator.next());
                iterator.remove();
            }
            notFull.signalAll();
            return taken;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Empties the queue and refuses every further offer.
     */
    public void disable() {
        disabled = true;
        lock.lock();
        try {
            pending.clear();
            notFull.signalAll();
        } finally {
            lock.unlock();
        }
    }

    /**
     * @return whether the queue refuses every offer
     */
    public boolean isDisabled() {
        return disabled;
    }

    /**
     * @return the number of waiting documents
     */
    public int size() {
        lock.lock();
        try {
            return pending.size();
        } finally {
            lock.unlock();
        }
    }

    /**
     * @return the documents left out since start-up because the queue was full or disabled
     */
    public long droppedCount() {
        return dropped.get();
    }

    private boolean awaitRoom(long deadline) throws InterruptedException {
        while (pending.size() >= capacity && !disabled) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                return false;
            }
            notFull.awaitNanos(remaining);
        }
        return !disabled;
    }
}
