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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ModelNamespaceParserTest {

    static final String BECPG_MODEL = """
            <?xml version="1.0" encoding="UTF-8"?>
            <model name="bcpg:bcpgmodel" xmlns="http://www.alfresco.org/model/dictionary/1.0">
              <imports>
                <import uri="http://www.alfresco.org/model/content/1.0" prefix="cm"/>
              </imports>
              <namespaces>
                <namespace uri="http://www.bcpg.fr/model/becpg/1.0" prefix="bcpg"/>
                <namespace uri="http://www.bcpg.fr/model/pack/1.0" prefix="pack"/>
              </namespaces>
            </model>
            """;

    @Test
    void readsTheDefinedNamespacesOnly() throws IOException {
        assertThat(ModelNamespaceParser.namespacesOf(BECPG_MODEL)).containsOnly(
                Map.entry("http://www.bcpg.fr/model/becpg/1.0", "bcpg"),
                Map.entry("http://www.bcpg.fr/model/pack/1.0", "pack"));
    }

    @Test
    void refusesADoctype() {
        String hostile = """
                <?xml version="1.0"?>
                <!DOCTYPE model [<!ENTITY secret SYSTEM "file:///etc/passwd">]>
                <model><namespaces><namespace uri="&secret;" prefix="x"/></namespaces></model>
                """;

        assertThatThrownBy(() -> ModelNamespaceParser.namespacesOf(hostile)).isInstanceOf(IOException.class);
    }

    @Test
    void refusesInvalidXml() {
        assertThatThrownBy(() -> ModelNamespaceParser.namespacesOf("<model>")).isInstanceOf(IOException.class);
    }
}
