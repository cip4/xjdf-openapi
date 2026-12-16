package org.cip4.xjdf.json.openapi;

import org.w3c.dom.Node;

import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;

/**
 * Utility class to extract xs:documentation from XSD nodes and convert to description
 */
public class DocumentationExtractor {

    private static final String XML_SCHEMA_NAMESPACE = "http://www.w3.org/2001/XMLSchema";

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
        if (node == null) {
            return null;
        }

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

    /**
     * Extract documentation for a referenced element.
     * <p>
     * Resolution order:
     * 1. documentation on the global referenced element itself
     * 2. documentation on the referenced element's inline complexType/simpleType
     * 3. documentation on the named type referenced by @type
     *
     * @param ref element name from xs:element/@ref
     * @param node local element node (used to access owner document)
     * @return documentation text or null
     */
    public String extractReferencedElementDocumentation(String ref, Node node) {
        if (ref == null || ref.trim().isEmpty() || node == null || node.getOwnerDocument() == null) {
            return null;
        }

        String refName = resolveLocalElementReferenceName(ref, node);
        if (refName == null) {
            return null;
        }

        Node referencedElement = evaluateNode(
            "/xs:schema/xs:element[@name='" + refName + "']",
            node.getOwnerDocument(),
            "Error evaluating referenced element XPath: "
        );
        if (referencedElement == null) {
            return null;
        }

        String description = extractDocumentation(referencedElement);
        if (description != null) {
            return description;
        }

        Node inlineType = evaluateNode(
            "xs:complexType | xs:simpleType",
            referencedElement,
            "Error evaluating inline type XPath: "
        );
        description = extractDocumentation(inlineType);
        if (description != null) {
            return description;
        }

        Node typeNode = referencedElement.getAttributes().getNamedItem("type");
        if (typeNode == null) {
            return null;
        }

        return extractTypeDocumentation(typeNode.getNodeValue(), referencedElement);
    }

    /**
     * Extract documentation from a named type.
     *
     * @param typeName type name from @type or @base
     * @param node context node used to access owner document
     * @return documentation text or null
     */
    public String extractTypeDocumentation(String typeName, Node node) {
        if (typeName == null || typeName.trim().isEmpty() || node == null || node.getOwnerDocument() == null) {
            return null;
        }

        String localTypeName = resolveLocalTypeName(typeName, node);
        if (localTypeName == null) {
            return null;
        }

        Node referencedType = evaluateNode(
            "/xs:schema/xs:simpleType[@name='" + localTypeName + "'] | /xs:schema/xs:complexType[@name='" + localTypeName + "']",
            node.getOwnerDocument(),
            "Error evaluating referenced type XPath: "
        );

        return extractDocumentation(referencedType);
    }

    public String fallbackPropertyDescription(String propertyName) {
        String normalizedName = propertyName == null || propertyName.trim().isEmpty() ? "unnamed property" : propertyName.trim();
        return "No schema documentation available for '" + normalizedName + "'.";
    }

    private String resolveLocalTypeName(String typeName, Node contextNode) {
        ResolvedQName resolvedQName = resolveQName(typeName, contextNode);
        if (resolvedQName == null || XML_SCHEMA_NAMESPACE.equals(resolvedQName.namespaceUri)) {
            return null;
        }

        if (!matchesTargetNamespace(resolvedQName.namespaceUri, contextNode)) {
            return null;
        }

        return resolvedQName.localName;
    }

    private String resolveLocalElementReferenceName(String ref, Node contextNode) {
        ResolvedQName resolvedQName = resolveQName(ref, contextNode);
        if (resolvedQName == null) {
            return null;
        }

        if (!matchesTargetNamespace(resolvedQName.namespaceUri, contextNode)) {
            return null;
        }

        return resolvedQName.localName;
    }

    private ResolvedQName resolveQName(String qName, Node contextNode) {
        if (qName == null || contextNode == null) {
            return null;
        }

        int separator = qName.indexOf(':');
        if (separator < 0) {
            return new ResolvedQName(qName, normalizeNamespace(contextNode.lookupNamespaceURI(null)));
        }

        if (separator == 0 || separator == qName.length() - 1) {
            return null;
        }

        String prefix = qName.substring(0, separator);
        String localName = qName.substring(separator + 1);
        String namespaceUri = normalizeNamespace(contextNode.lookupNamespaceURI(prefix));
        if (namespaceUri == null) {
            return null;
        }

        return new ResolvedQName(localName, namespaceUri);
    }

    private boolean matchesTargetNamespace(String namespaceUri, Node contextNode) {
        String targetNamespace = normalizeNamespace(getSchemaTargetNamespace(contextNode));
        return targetNamespace == null ? namespaceUri == null : targetNamespace.equals(namespaceUri);
    }

    private String normalizeNamespace(String namespaceUri) {
        if (namespaceUri == null) {
            return null;
        }
        String normalized = namespaceUri.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private Node evaluateNode(String expression, Node context, String errorPrefix) {
        try {
            return (Node) xPath.evaluate(expression, context, XPathConstants.NODE);
        } catch (Exception e) {
            throw new RuntimeException(errorPrefix + expression, e);
        }
    }

    private String getSchemaTargetNamespace(Node contextNode) {
        if (contextNode == null || contextNode.getOwnerDocument() == null || contextNode.getOwnerDocument().getDocumentElement() == null) {
            return null;
        }

        String targetNamespace = contextNode.getOwnerDocument()
            .getDocumentElement()
            .getAttribute("targetNamespace");
        return targetNamespace == null ? null : targetNamespace.trim();
    }

    private static class ResolvedQName {
        private final String localName;
        private final String namespaceUri;

        private ResolvedQName(String localName, String namespaceUri) {
            this.localName = localName;
            this.namespaceUri = namespaceUri;
        }
    }
}
