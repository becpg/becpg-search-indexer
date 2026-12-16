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
package fr.becpg.search.indexer.closure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

class CascadeBudgetTest {

    @Test
    void grantsEveryCandidateWithinTheLimit() {
        CascadeBudget budget = new CascadeBudget(3);

        assertThat(budget.take(List.of("a", "b"), "test")).containsExactly("a", "b");
        assertThat(budget.remaining()).isEqualTo(1);
    }

    @Test
    void capsTheCandidatesBeyondTheLimit() {
        CascadeBudget budget = new CascadeBudget(3);
        budget.take(List.of("a", "b"), "test");

        assertThat(budget.take(List.of("c", "d"), "test")).containsExactly("c");
        assertThat(budget.take(List.of("e"), "test")).isEmpty();
    }

    @Test
    void resetStartsANewCycle() {
        CascadeBudget budget = new CascadeBudget(1);
        budget.take(List.of("a", "b"), "test");

        budget.reset();

        assertThat(budget.remaining()).isEqualTo(1);
    }

    @Test
    void rejectsANegativeLimit() {
        assertThrows(IllegalArgumentException.class, () -> new CascadeBudget(-1));
    }
}
