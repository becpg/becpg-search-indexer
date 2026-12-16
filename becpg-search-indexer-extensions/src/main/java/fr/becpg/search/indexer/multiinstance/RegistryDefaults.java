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
package fr.becpg.search.indexer.multiinstance;

import java.util.Map;

/**
 * The {@code defaults} section of the instance registry.
 *
 * @param indexPrefix prefix of the node index name when an entry sets no {@code index} ({@code <indexPrefix><id>})
 * @param repositoryUrlTemplate repository URL with an {@code {id}} placeholder, used when an entry sets no {@code repository.url}; may be {@code null}
 * @param overrides whitelisted properties applied to every instance, before the entry's own overrides
 */
record RegistryDefaults(String indexPrefix, String repositoryUrlTemplate, Map<String, String> overrides) {

    /** Default of {@code defaults.indexPrefix}. */
    static final String DEFAULT_INDEX_PREFIX = "becpg-";

    RegistryDefaults {
        overrides = Map.copyOf(overrides);
    }
}
