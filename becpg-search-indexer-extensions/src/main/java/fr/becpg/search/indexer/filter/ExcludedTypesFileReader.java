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
package fr.becpg.search.indexer.filter;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.util.ResourceUtils;

/**
 * Reads the generated list of excluded types: one prefixed QName per line, blank lines and lines starting with {@value #COMMENT_PREFIX} ignored.
 */
public class ExcludedTypesFileReader {

    /** Start of a comment line. */
    public static final String COMMENT_PREFIX = "#";

    private static final String SCHEME_SEPARATOR = ":";

    private final ResourceLoader resourceLoader = new DefaultResourceLoader();

    /**
     * Reads the types of a file.
     *
     * @param location a Spring resource location ({@code file:}, {@code classpath:}) or a plain file path; blank for none
     * @return the types, empty when no location is set
     * @throws UncheckedIOException when the file cannot be read, so that a wrong location stops the indexer instead of indexing every type
     */
    public List<String> read(String location) {
        if (location == null || location.isBlank()) {
            return List.of();
        }
        Resource resource = resourceLoader.getResource(toResourceLocation(location.trim()));
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            return typesOf(reader);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the excluded types file " + location, e);
        }
    }

    private static List<String> typesOf(BufferedReader reader) throws IOException {
        List<String> types = new ArrayList<>();
        String line = reader.readLine();
        while (line != null) {
            String type = line.trim();
            if (!type.isEmpty() && !type.startsWith(COMMENT_PREFIX)) {
                types.add(type);
            }
            line = reader.readLine();
        }
        return types;
    }

    private static String toResourceLocation(String location) {
        if (location.contains(SCHEME_SEPARATOR)) {
            return location;
        }
        return ResourceUtils.FILE_URL_PREFIX + location;
    }
}
