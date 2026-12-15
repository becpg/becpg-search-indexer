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
package fr.becpg.search.indexer.closure;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Caps the number of entities an indexing cycle updates because something they use or reference changed.
 * <p>
 * A raw material used by tens of thousands of products would otherwise rewrite them all within one chunk. The entities beyond the cap keep their previous closure until they are written again; the first refusal of a cycle is logged at WARN, the total at the start of the next cycle. Thread-safe.
 */
public class CascadeBudget {

    private static final Logger LOGGER = LoggerFactory.getLogger(CascadeBudget.class);

    private final int limit;
    private final AtomicInteger used = new AtomicInteger();
    private final AtomicLong skipped = new AtomicLong();
    private final AtomicBoolean reported = new AtomicBoolean();

    /**
     * @param limit the maximum number of entities updated by cascade in one cycle
     * @throws IllegalArgumentException if the limit is negative
     */
    public CascadeBudget(int limit) {
        if (limit < 0) {
            throw new IllegalArgumentException("The closure cascade limit cannot be negative: " + limit);
        }
        this.limit = limit;
    }

    /**
     * Starts a new cycle, reporting the entities the previous one left stale.
     */
    public void reset() {
        long previouslySkipped = skipped.getAndSet(0);
        if (previouslySkipped > 0) {
            LOGGER.info("Closure cascade: the previous cycle left {} entities with a stale closure (limit {})",
                    previouslySkipped, limit);
        }
        used.set(0);
        reported.set(false);
    }

    /**
     * @return the number of entities that can still be updated by cascade in this cycle
     */
    public int remaining() {
        return Math.max(0, limit - used.get());
    }

    /**
     * Grants the first candidates the budget still allows.
     *
     * @param candidates the entities to update by cascade
     * @param reason what changed, for the log
     * @param <T> the candidate type
     * @return the candidates granted, in order
     */
    public <T> List<T> take(List<T> candidates, String reason) {
        int granted = grant(candidates.size());
        if (granted < candidates.size()) {
            reportCap(candidates.size() - granted, reason);
        }
        return new ArrayList<>(candidates.subList(0, granted));
    }

    /**
     * Counts candidates refused without being listed, because the budget was exhausted before they were looked for.
     *
     * @param reason what changed, for the log
     */
    public void refuseUnknown(String reason) {
        reportCap(0, reason);
    }

    private int grant(int requested) {
        while (true) {
            int current = used.get();
            int granted = Math.min(requested, Math.max(0, limit - current));
            if (used.compareAndSet(current, current + granted)) {
                return granted;
            }
        }
    }

    private void reportCap(int refused, String reason) {
        skipped.addAndGet(refused);
        if (reported.compareAndSet(false, true)) {
            LOGGER.warn("Closure cascade capped at {} entities this cycle: {} updates skipped and the next ones too ({})",
                    limit, refused, reason);
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Closure cascade capped: {} updates skipped ({})", refused, reason);
        }
    }
}
