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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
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
 * Reads the namespaces a content model defines from its M2 XML ({@code <model><namespaces><namespace uri="..." prefix="..."/>}). The {@code <imports>} are left out: they are defined by another model, which the repository lists too.
 * <p>
 * The parser refuses any DOCTYPE and external entity, so a hostile response cannot read local files.
 */
final class ModelNamespaceParser {

    private static final String NAMESPACES = "namespaces";
    private static final String NAMESPACE = "namespace";
    private static final String URI = "uri";
    private static final String PREFIX = "prefix";
    private static final String DISALLOW_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl";

    private ModelNamespaceParser() {
    }

    /**
     * @param modelXml the M2 XML of a model
     * @return the namespaces it defines, URI to prefix
     * @throws IOException when the XML cannot be parsed
     */
    static Map<String, String> namespacesOf(String modelXml) throws IOException {
        Map<String, String> namespaces = new LinkedHashMap<>();
        Document document = parse(modelXml);
        NodeList sections = document.getDocumentElement().getChildNodes();
        for (int index = 0; index < sections.getLength(); index++) {
            Node section = sections.item(index);
            if (section instanceof Element element && NAMESPACES.equals(localNameOf(element))) {
                readNamespaces(element, namespaces);
            }
        }
        return namespaces;
    }

    private static void readNamespaces(Element section, Map<String, String> namespaces) {
        NodeList children = section.getChildNodes();
        for (int index = 0; index < children.getLength(); index++) {
            if (children.item(index) instanceof Element namespace && NAMESPACE.equals(localNameOf(namespace))
                    && namespace.hasAttribute(URI) && namespace.hasAttribute(PREFIX)) {
                namespaces.put(namespace.getAttribute(URI), namespace.getAttribute(PREFIX));
            }
        }
    }

    private static String localNameOf(Element element) {
        return element.getLocalName() == null ? element.getTagName() : element.getLocalName();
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
