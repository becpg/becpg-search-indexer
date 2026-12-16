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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Reads the types and aspects of a content model from its M2 XML: parent, mandatory aspects, typed properties and peer
 * associations, every name in Clark notation ({@code {uri}localName}), resolved with the namespaces and imports of the
 * model. The parser refuses any DOCTYPE and external entity, so a hostile response cannot read local files.
 */
public final class M2ModelReader {

    private static final String DISALLOW_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl";
    private static final String PREFIX = "prefix";
    private static final String URI = "uri";
    private static final String NAME = "name";

    private M2ModelReader() {
    }

    /**
     * The classes and namespaces of one model.
     *
     * @param namespaces the namespaces the model defines, URI to prefix
     * @param classes its types and aspects, by Clark name
     * @param types the Clark names of its types (not aspects)
     */
    public record M2Model(Map<String, String> namespaces, Map<String, M2Class> classes, List<String> types) {
    }

    /**
     * A type or an aspect.
     *
     * @param parent the parent class, {@code null} for none
     * @param mandatoryAspects the mandatory aspects
     * @param properties the data type of each property ({@code {http://www.alfresco.org/model/dictionary/1.0}text})
     * @param associations the peer associations
     */
    public record M2Class(String parent, List<String> mandatoryAspects, Map<String, String> properties, List<String> associations) {
    }

    /**
     * @param modelXml the M2 XML of a model
     * @return its namespaces and classes
     * @throws IOException when the XML cannot be parsed
     */
    public static M2Model read(String modelXml) throws IOException {
        Element root = parse(modelXml).getDocumentElement();
        Map<String, String> uriByPrefix = new HashMap<>();
        Map<String, String> namespaces = new LinkedHashMap<>();
        for (Element section : children(root, "imports")) {
            for (Element imported : children(section, "import")) {
                uriByPrefix.put(imported.getAttribute(PREFIX), imported.getAttribute(URI));
            }
        }
        for (Element section : children(root, "namespaces")) {
            for (Element namespace : children(section, "namespace")) {
                uriByPrefix.put(namespace.getAttribute(PREFIX), namespace.getAttribute(URI));
                namespaces.put(namespace.getAttribute(URI), namespace.getAttribute(PREFIX));
            }
        }
        Map<String, M2Class> classes = new LinkedHashMap<>();
        List<String> types = new ArrayList<>();
        for (String[] kind : new String[][] { { "types", "type" }, { "aspects", "aspect" } }) {
            for (Element section : children(root, kind[0])) {
                for (Element declaration : children(section, kind[1])) {
                    String name = toClark(declaration.getAttribute(NAME), uriByPrefix);
                    if (name != null) {
                        classes.put(name, readClass(declaration, uriByPrefix));
                        if ("type".equals(kind[1])) {
                            types.add(name);
                        }
                    }
                }
            }
        }
        return new M2Model(namespaces, classes, types);
    }

    private static M2Class readClass(Element declaration, Map<String, String> uriByPrefix) {
        String parent = null;
        for (Element element : children(declaration, "parent")) {
            parent = toClark(element.getTextContent(), uriByPrefix);
        }
        List<String> aspects = new ArrayList<>();
        for (Element section : children(declaration, "mandatory-aspects")) {
            for (Element aspect : children(section, "aspect")) {
                addIfPresent(aspects, toClark(aspect.getTextContent(), uriByPrefix));
            }
        }
        Map<String, String> properties = new LinkedHashMap<>();
        for (Element section : children(declaration, "properties")) {
            for (Element property : children(section, "property")) {
                String name = toClark(property.getAttribute(NAME), uriByPrefix);
                List<Element> type = children(property, "type");
                String dataType = type.isEmpty() ? null : toClark(type.get(0).getTextContent(), uriByPrefix);
                if (name != null && dataType != null) {
                    properties.put(name, dataType);
                }
            }
        }
        List<String> associations = new ArrayList<>();
        for (Element section : children(declaration, "associations")) {
            for (Element association : children(section, "association")) {
                addIfPresent(associations, toClark(association.getAttribute(NAME), uriByPrefix));
            }
        }
        return new M2Class(parent, aspects, properties, associations);
    }

    private static void addIfPresent(List<String> list, String value) {
        if (value != null && !list.contains(value)) {
            list.add(value);
        }
    }

    /**
     * @param prefixed a prefixed name ({@code bcpg:ingList})
     * @param uriByPrefix the prefixes the model knows
     * @return its Clark name, {@code null} when the prefix is unknown or the name blank
     */
    static String toClark(String prefixed, Map<String, String> uriByPrefix) {
        if (prefixed == null || prefixed.isBlank()) {
            return null;
        }
        String name = prefixed.strip();
        int colon = name.indexOf(':');
        if (colon < 0) {
            return null;
        }
        String uri = uriByPrefix.get(name.substring(0, colon));
        return uri == null ? null : "{" + uri + "}" + name.substring(colon + 1);
    }

    private static List<Element> children(Element parent, String localName) {
        List<Element> elements = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for (int index = 0; index < nodes.getLength(); index++) {
            Node node = nodes.item(index);
            if (node instanceof Element element && localName.equals(element.getLocalName() == null ? element.getTagName()
                    : element.getLocalName())) {
                elements.add(element);
            }
        }
        return elements;
    }

    private static Document parse(String xml) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(DISALLOW_DOCTYPE, true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            return builder.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("Invalid model XML: " + e.getMessage(), e);
        }
    }
}
