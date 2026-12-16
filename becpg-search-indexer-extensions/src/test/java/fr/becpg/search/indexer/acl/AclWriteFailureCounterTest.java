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
package fr.becpg.search.indexer.acl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;

import org.alfresco.reindexing.writers.BulkItemFailureListener;

class AclWriteFailureCounterTest {

    private static final String NODE_REF = "workspace://SpacesStore/abc";
    private static final String ERROR_TYPE = "mapper_parsing_exception";
    private static final String ERROR_REASON = "bad field";

    private final AclWriteFailureCounter counter = new AclWriteFailureCounter();

    @Test
    void countsAndForwardsToTheDeadLetterListener() {
        BulkItemFailureListener deadLetter = mock(BulkItemFailureListener.class);

        counter.listenerDelegatingTo(deadLetter).onBulkItemFailure(1L, NODE_REF, 10L, ERROR_TYPE, ERROR_REASON);

        assertEquals(1L, counter.getFailureCount());
        verify(deadLetter).onBulkItemFailure(1L, NODE_REF, 10L, ERROR_TYPE, ERROR_REASON);
    }

    @Test
    void countsWithoutDeadLetterListener() {
        BulkItemFailureListener listener = counter.listenerDelegatingTo(null);

        listener.onBulkItemFailure(1L, NODE_REF, 10L, ERROR_TYPE, ERROR_REASON);
        listener.onBulkItemFailure(2L, NODE_REF, 10L, ERROR_TYPE, ERROR_REASON);

        assertEquals(2L, counter.getFailureCount());
    }
}
