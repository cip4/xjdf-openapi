package org.cip4.xjdf.json.openapi;

import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;

/**
 * Utility class to extract xs:documentation from XSD nodes and convert to description
 */
public class DocumentationExtractor {

    private final XPath xPath;

    public DocumentationExtractor(XPath xPath) {
        this.xPath = xPath;
    }

    /**
     * Extract documentation text from xs:annotation/xs:documentation child of a node
     * @param node The node to extract documentation from
     * @return The documentation text, or null if no documentation is found
     */
    public String extractDocumentation(Node node) {
        try {
            Node docNode = (Node) xPath.evaluate("xs:annotation/xs:documentation", node, XPathConstants.NODE);
            if (docNode != null) {
                String text = docNode.getTextContent();
                if (text != null && !text.trim().isEmpty()) {
                    return text.trim();
                }
            }
        } catch (Exception e) {
            // Silently ignore XPath evaluation errors
        }
        return null;
    }
}
