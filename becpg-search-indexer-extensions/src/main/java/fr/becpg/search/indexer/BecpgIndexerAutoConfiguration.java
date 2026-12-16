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
package fr.becpg.search.indexer;


import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

/**
 * Entry point of the beCPG extensions: registers every bean under {@code fr.becpg.search.indexer}
 * in the batch indexing application, which only has to carry this jar on its classpath.
 * <p>
 * The {@code multiinstance} package is left out: it holds the parent process of the multi-instance mode,
 * whose beans must never exist in a single-instance application nor in a child context.
 */
@AutoConfiguration
@ComponentScan(basePackages = "fr.becpg.search.indexer",
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = "fr\\.becpg\\.search\\.indexer\\.multiinstance\\..*"))
public class BecpgIndexerAutoConfiguration {
}
