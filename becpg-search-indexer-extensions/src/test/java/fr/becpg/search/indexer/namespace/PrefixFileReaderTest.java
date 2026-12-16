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
package fr.becpg.search.indexer.namespace;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PrefixFileReaderTest {

    @TempDir
    Path folder;

    @Test
    void readsThePrefixFile() throws IOException {
        Path file = folder.resolve("prefixes.json");
        Files.writeString(file, "{\"prefixUriMap\":{\"http://www.bcpg.fr/model/becpg/1.0\":\"bcpg\"}}");

        assertThat(PrefixFileReader.read(file.toUri().toString())).containsEntry("http://www.bcpg.fr/model/becpg/1.0", "bcpg");
    }

    @Test
    void readsNothingFromAMissingFile() {
        assertThat(PrefixFileReader.read(folder.resolve("missing.json").toUri().toString())).isEmpty();
    }
}
