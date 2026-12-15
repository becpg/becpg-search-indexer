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
package fr.becpg.search.indexer.namespace;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

import org.alfresco.reindexing.domain.namespace.response.PrefixUriMapping;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.ResourceLoader;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Reads the static prefix file of the upstream indexer ({@code alfresco.reindex.prefixes-file}, same format as {@code PrefixNamespaceConfig}), the fallback the repository prefixes are merged onto.
 */
final class PrefixFileReader {

    /** The file upstream bundles when {@code alfresco.reindex.prefixes-file} is blank. */
    static final String BUNDLED_PREFIXES_FILE = "classpath:reindex.prefixes-file.json";

    private static final Logger LOGGER = LoggerFactory.getLogger(PrefixFileReader.class);
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    private PrefixFileReader() {
    }

    /**
     * @param location the file location ({@code file:}, {@code classpath:}), blank for the bundled file
     * @return its prefixes, URI to prefix; empty when it cannot be read
     */
    static Map<String, String> read(String location) {
        String effective = location == null || location.isBlank() ? BUNDLED_PREFIXES_FILE : location;
        ResourceLoader loader = new DefaultResourceLoader();
        try (InputStream input = loader.getResource(effective).getInputStream()) {
            Map<String, String> prefixes = JSON_MAPPER.readValue(input, PrefixUriMapping.class).prefixUriMap();
            return prefixes == null ? Map.of() : prefixes;
        } catch (IOException e) {
            LOGGER.warn("Cannot read the namespace prefix file {}: {}", effective, e.getMessage());
            return Map.of();
        }
    }
}
