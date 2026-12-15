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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExcludedTypesFileReaderTest {

    private static final String CONTENT = String.join("\n", "# generated", "bcpg:compoList", "", "  qa:nc  ");

    private final ExcludedTypesFileReader reader = new ExcludedTypesFileReader();

    @TempDir
    Path folder;

    @Test
    void readsOneTypePerLineFromAPlainPath() throws IOException {
        Path file = write();

        assertEquals(List.of("bcpg:compoList", "qa:nc"), reader.read(file.toString()));
    }

    @Test
    void readsAFileLocation() throws IOException {
        Path file = write();

        assertEquals(List.of("bcpg:compoList", "qa:nc"), reader.read(file.toUri().toString()));
    }

    @Test
    void readsNothingWithoutLocation() {
        assertTrue(reader.read(" ").isEmpty());
    }

    @Test
    void refusesAMissingFile() {
        String missing = folder.resolve("missing.txt").toString();

        assertThrows(UncheckedIOException.class, () -> reader.read(missing));
    }

    private Path write() throws IOException {
        return Files.writeString(folder.resolve("excluded.txt"), CONTENT, StandardCharsets.UTF_8);
    }
}
