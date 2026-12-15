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
