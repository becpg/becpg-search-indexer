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
package fr.becpg.search.indexer.datalist;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class DatalistModelBuilderTest {

    private static final String DICTIONARY = """
            <model name="d:dictionary" xmlns="http://www.alfresco.org/model/dictionary/1.0">
              <namespaces><namespace uri="http://www.alfresco.org/model/dictionary/1.0" prefix="d"/></namespaces>
            </model>""";

    private static final String BECPG = """
            <model name="bcpg:becpgmodel" xmlns="http://www.alfresco.org/model/dictionary/1.0">
              <imports><import uri="http://www.alfresco.org/model/dictionary/1.0" prefix="d"/>
                <import uri="http://www.alfresco.org/model/content/1.0" prefix="cm"/></imports>
              <namespaces><namespace uri="http://www.bcpg.fr/model/becpg/1.0" prefix="bcpg"/></namespaces>
              <types>
                <type name="bcpg:entityListItem"><parent>cm:content</parent>
                  <properties><property name="bcpg:sort"><type>d:int</type></property></properties></type>
                <type name="bcpg:toxList"><parent>bcpg:entityListItem</parent>
                  <properties><property name="bcpg:toxValue"><type>d:double</type></property>
                    <property name="bcpg:toxNote"><type>d:content</type></property></properties>
                  <associations><association name="bcpg:toxIng"/></associations></type>
                <type name="bcpg:reqCtrlList"><parent>bcpg:entityListItem</parent>
                  <properties><property name="bcpg:rclMessage"><type>d:mltext</type></property></properties></type>
                <type name="bcpg:rawMaterial"><parent>cm:content</parent></type>
              </types>
              <aspects>
                <aspect name="bcpg:commentAspect">
                  <properties><property name="bcpg:comment"><type>d:text</type></property></properties></aspect>
              </aspects>
            </model>""";

    private static final String CLIENT = """
            <model name="xx:clientModel" xmlns="http://www.alfresco.org/model/dictionary/1.0">
              <imports><import uri="http://www.alfresco.org/model/dictionary/1.0" prefix="d"/>
                <import uri="http://www.bcpg.fr/model/becpg/1.0" prefix="b"/></imports>
              <namespaces><namespace uri="http://client.example/model/1.0" prefix="xx"/></namespaces>
              <types>
                <type name="xx:sensoryList"><parent>b:entityListItem</parent>
                  <properties><property name="xx:texture"><type>d:text</type></property></properties>
                  <mandatory-aspects><aspect>b:commentAspect</aspect></mandatory-aspects></type>
              </types>
            </model>""";

    private DatalistModel build(List<String> excluded) throws Exception {
        return new DatalistModelBuilder(List.of(M2ModelReader.read(DICTIONARY), M2ModelReader.read(BECPG), M2ModelReader.read(CLIENT)))
                .build(new DatalistModelBuilder.Selection(List.of("bcpg:entityListItem"), excluded, List.of()));
    }

    @Test
    void nestsEveryListTypeOfEveryModelWithItsInheritedAndAspectFields() throws Exception {
        DatalistModel model = build(List.of("bcpg:reqCtrlList"));

        assertThat(model.typeNames()).containsExactly("bcpg:toxList", "xx:sensoryList");
        assertThat(model.type("xx:sensoryList").orElseThrow().fields()).containsExactly(
                new DatalistField("bcpg:comment", DatalistFieldKind.TEXT), new DatalistField("bcpg:sort", DatalistFieldKind.LONG),
                new DatalistField("xx:texture", DatalistFieldKind.TEXT));
        assertThat(model.type("bcpg:toxList").orElseThrow().fields()).containsExactly(
                new DatalistField("bcpg:sort", DatalistFieldKind.LONG), new DatalistField("bcpg:toxIng", DatalistFieldKind.ASSOC),
                new DatalistField("bcpg:toxValue", DatalistFieldKind.DOUBLE));
    }

    @Test
    void nestsTheExcludedListsOnceTheExclusionIsLifted() throws Exception {
        assertThat(build(List.of()).typeNames()).contains("bcpg:reqCtrlList");
    }

    @Test
    void refusesADoctype() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> M2ModelReader.read(
                "<!DOCTYPE m [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><model>&x;</model>")).isInstanceOf(java.io.IOException.class);
    }
}
