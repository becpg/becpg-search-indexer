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
