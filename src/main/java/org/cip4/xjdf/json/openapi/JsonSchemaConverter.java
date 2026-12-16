package org.cip4.xjdf.json.openapi;

import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpressionException;

import org.cip4.xjdf.json.openapi.model.Model;
import org.cip4.xjdf.json.openapi.model.Schema;
import org.cip4.xjdf.json.openapi.model.Schemas;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;

public class JsonSchemaConverter
{

	public static final String PREFIX = "#/$defs/";
	private final Document doc;
	private final XPath xPath;
	private final DocumentationExtractor documentationExtractor;

	public static final String XJDF_SCHEMA = "https://schema.cip4.org/jdfschema_2_2/xjdf.json";
	public static final String XJMF_SCHEMA = "https://schema.cip4.org/jdfschema_2_2/xjmf.json";

	public JsonSchemaConverter(InputStream sourceXsd)
	{
		final SchemaReader reader = new SchemaReader();
		this.doc = reader.readXml(sourceXsd);
		this.xPath = reader.getXPath();
		this.documentationExtractor = new DocumentationExtractor(this.xPath);
	}

	public Schemas convert(OutputStream xjdfOutputStream, OutputStream xjmfOutputStream)
	{
		final ObjectMapper objectMapper = new ObjectMapper();
		objectMapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
		objectMapper.setSerializationInclusion(JsonInclude.Include.NON_DEFAULT);

		final ObjectWriter objectWriter = objectMapper.writerWithDefaultPrettyPrinter();
		final Schemas schemaMap = new Schemas();
		final Map<String, String> xjdfTypes = new HashMap<>();

		if (xjdfOutputStream != null)
		{
			final Schema xjdfSchema = convertModel("XJDF");
			ensurePropertyDescriptions(xjdfSchema);
			xjdfSchema.id("https://schema.cip4.org/jdfschema_2_2/xjdf.json");

			try (OutputStreamWriter writer = new OutputStreamWriter(xjdfOutputStream, StandardCharsets.UTF_8))
			{
				writer.write(objectWriter.writeValueAsString(xjdfSchema));
			}
			catch (final Exception e)
			{
				throw new RuntimeException("Error writing XJDF schema", e);
			}
			schemaMap.put("XJDF", xjdfSchema);
			xjdfSchema.defs().forEach((key, value) -> xjdfTypes.put(key, xjdfSchema.id() + PREFIX + key));
		}

		if (xjmfOutputStream != null)
		{
			final Schema xjmfSchema = convertModel("XJMF", xjdfTypes);
			ensurePropertyDescriptions(xjmfSchema);
			xjmfSchema.id("https://schema.cip4.org/jdfschema_2_2/xjmf.json");

			try (OutputStreamWriter writer = new OutputStreamWriter(xjmfOutputStream, StandardCharsets.UTF_8))
			{
				writer.write(objectWriter.writeValueAsString(xjmfSchema));
			}
			catch (final Exception e)
			{
				throw new RuntimeException("Error writing XJMF schema", e);
			}

			schemaMap.put("XJMF", xjmfSchema);
		}
		return schemaMap;
	}

	public Schema convertModel(String root)
	{
		return convertModel(root, new HashMap<>());
	}

	public Schema convertModel(String root, Map<String, String> referencedTypes)
	{
		final TypeTranslator nameTranslator = new TypeTranslator(PREFIX, referencedTypes);
		final Schemas defs = new Schemas();
		convertNamedElement(root, nameTranslator, defs);
		final Schema xjdfSchema = defs.remove(root);
		xjdfSchema.schema("https://json-schema.org/draft/2020-12/schema");
		xjdfSchema.defs(defs);
		ensurePropertyDescriptions(xjdfSchema);
		return xjdfSchema;
	}

	private void convertNamedType(String typeName, TypeTranslator nameTranslator, Schemas schemas)
	{
		if (schemas.containsKey(typeName) || nameTranslator.isExternalType(typeName))
		{
			return;
		}

		try
		{
			final Node typeNode = (Node) xPath.evaluate(
					"/xs:schema/xs:simpleType[@name='" + typeName + "'] | /xs:schema/xs:complexType[@name='" + typeName + "']", doc, XPathConstants.NODE);

			if ("simpleType".equals(typeNode.getLocalName()))
			{
				convertSimpleType(typeNode, nameTranslator, schemas);
			}
			else
			{
				convertComplexType(typeNode, nameTranslator, schemas);
			}
		}
		catch (final XPathExpressionException e)
		{
			throw new RuntimeException("Error evaluating XPath for named type: " + typeName, e);
		}
	}

	private void convertSimpleType(Node typeNode, TypeTranslator nameTranslator, Schemas schemas)
	{
		final Model schema = SimpleType.create(typeNode, new Context(xPath, nameTranslator, typeNode)).getModel();

		schemas.put(schema.getName(), schema.getSchema());
		convertExtendedTypes(typeNode, nameTranslator, schemas);
	}

	private void convertComplexType(Node typeNode, TypeTranslator nameTranslator, Schemas schemas)
	{
		final Model schema = new ComplexType(new Context(xPath, nameTranslator, typeNode)).getModel();
		schemas.put(schema.getName(), schema.getSchema());

		convertReferencedElements(typeNode, nameTranslator, schemas);
		convertReferencedTypes(typeNode, nameTranslator, schemas);
		convertExtendedTypes(typeNode, nameTranslator, schemas);
	}

	private void convertNamedElement(String elementName, TypeTranslator nameTranslator, Schemas schemas)
	{
		try
		{
			final Node element = (Node) xPath.evaluate("/xs:schema/xs:element[@name='" + elementName + "']", doc, XPathConstants.NODE);

			convertReferencedTypes(element, nameTranslator, schemas);
			convertSubstituteElements(elementName, nameTranslator, schemas);

			if ((element.getAttributes().getNamedItem("abstract") != null && "true".equals(element.getAttributes().getNamedItem("abstract").getNodeValue()))
					|| element.getAttributes().getNamedItem("substitutionGroup") != null)
			{
				return;
			}

			final Model schema = new NamedElement(new Context(xPath, nameTranslator, element)).getModel();
			schemas.put(schema.getName(), schema.getSchema());

			convertReferencedElements(element, nameTranslator, schemas);
			convertExtendedTypes(element, nameTranslator, schemas);
		}
		catch (final XPathExpressionException e)
		{
			throw new RuntimeException("Error evaluating XPath for named element: " + elementName, e);
		}
	}

	private void convertReferencedTypes(Node node, TypeTranslator nameTranslator, Schemas schemas)
	{
		try
		{
			final NodeList types = (NodeList) xPath.evaluate(".//@type | .//@itemType", node, XPathConstants.NODESET);

			for (int i = 0; i < types.getLength(); i++)
			{
				final String typeName = types.item(i).getNodeValue();
				convertNamedType(typeName, nameTranslator, schemas);
			}
		}
		catch (final XPathExpressionException e)
		{
			throw new RuntimeException("Error evaluating XPath for referenced types", e);
		}
	}

	private void convertExtendedTypes(Node element, TypeTranslator nameTranslator, Schemas schemas)
	{
		try
		{
			final NodeList elements = (NodeList) xPath.evaluate(".//@base", element, XPathConstants.NODESET);

			for (int i = 0; i < elements.getLength(); i++)
			{
				convertNamedType(elements.item(i).getNodeValue(), nameTranslator, schemas);
			}
		}
		catch (final XPathExpressionException e)
		{
			throw new RuntimeException("Error evaluating XPath for extended types", e);
		}
	}

	private void convertReferencedElements(Node node, TypeTranslator nameTranslator, Schemas schemas)
	{
		try
		{
			final NodeList elements = (NodeList) xPath.evaluate(".//xs:element/@ref", node, XPathConstants.NODESET);

			for (int i = 0; i < elements.getLength(); i++)
			{
				final String elementName = elements.item(i).getNodeValue();
				if (!schemas.containsKey(elementName) && !nameTranslator.isExternalType(elementName))
				{
					convertNamedElement(elementName, nameTranslator, schemas);
				}
			}
		}
		catch (final XPathExpressionException e)
		{
			throw new RuntimeException("Error evaluating XPath for referenced elements", e);
		}
	}

	private void convertSubstituteElements(String elementName, TypeTranslator nameTranslator, Schemas schemas)
	{
		try
		{
			final NodeList elements = (NodeList) xPath.evaluate("/xs:schema/xs:element[@substitutionGroup='" + elementName + "']/@name", doc,
					XPathConstants.NODESET);

			for (int i = 0; i < elements.getLength(); i++)
			{
				convertNamedElement(elements.item(i).getNodeValue(), nameTranslator, schemas);
			}
		}
		catch (final XPathExpressionException e)
		{
			throw new RuntimeException("Error evaluating XPath for substitute elements", e);
		}
	}

	private void ensurePropertyDescriptions(Schema rootSchema)
	{
		final Set<Schema> visited = Collections.newSetFromMap(new IdentityHashMap<>());
		ensurePropertyDescriptionsRecursive(rootSchema, rootSchema, visited);
	}

	private void ensurePropertyDescriptionsRecursive(Schema schema, Schema rootSchema, Set<Schema> visited)
	{
		if (schema == null || !visited.add(schema))
		{
			return;
		}

		if (schema.properties() != null)
		{
			for (final Map.Entry<String, Schema> propertyEntry : schema.properties().entrySet())
			{
				Schema propertySchema = propertyEntry.getValue();
				if (propertySchema == null)
				{
					continue;
				}

				if (isBlank(propertySchema.description()))
				{
					String description = inferDescription(propertySchema, rootSchema, new HashMap<>());
					if (isBlank(description))
					{
						description = documentationExtractor.fallbackPropertyDescription(propertyEntry.getKey());
					}
					propertySchema = withDescription(propertySchema, description);
					propertyEntry.setValue(propertySchema);
				}

				ensurePropertyDescriptionsRecursive(propertySchema, rootSchema, visited);
			}
		}

		ensurePropertyDescriptionsRecursive(schema.items(), rootSchema, visited);
		ensurePropertyDescriptionsRecursiveList(schema.allOf(), rootSchema, visited);
		ensurePropertyDescriptionsRecursiveList(schema.oneOf(), rootSchema, visited);
		ensurePropertyDescriptionsRecursiveList(schema.anyOf(), rootSchema, visited);
		ensurePropertyDescriptionsRecursive(schema.not(), rootSchema, visited);

		if (schema.defs() != null)
		{
			for (final Schema definition : schema.defs().values())
			{
				ensurePropertyDescriptionsRecursive(definition, rootSchema, visited);
			}
		}
	}

	private void ensurePropertyDescriptionsRecursiveList(List<Schema> schemas, Schema rootSchema, Set<Schema> visited)
	{
		if (schemas == null)
		{
			return;
		}

		for (final Schema childSchema : schemas)
		{
			ensurePropertyDescriptionsRecursive(childSchema, rootSchema, visited);
		}
	}

	private Schema withDescription(Schema schema, String description)
	{
		if (schema.ref() != null && schema.type() == null)
		{
			return new Schema().allOf(schema).description(description);
		}

		schema.description(description);
		return schema;
	}

	private String inferDescription(Schema schema, Schema rootSchema, Map<String, Boolean> seenRefs)
	{
		if (schema == null)
		{
			return null;
		}

		if (!isBlank(schema.description()))
		{
			return schema.description();
		}

		if (schema.ref() != null)
		{
			final String referenceDescription = inferDescriptionFromReference(schema.ref(), rootSchema, seenRefs);
			if (!isBlank(referenceDescription))
			{
				return referenceDescription;
			}
		}

		final String descriptionFromItems = inferDescription(schema.items(), rootSchema, seenRefs);
		if (!isBlank(descriptionFromItems))
		{
			return descriptionFromItems;
		}

		final String descriptionFromAllOf = inferDescriptionFromList(schema.allOf(), rootSchema, seenRefs);
		if (!isBlank(descriptionFromAllOf))
		{
			return descriptionFromAllOf;
		}

		final String descriptionFromOneOf = inferDescriptionFromList(schema.oneOf(), rootSchema, seenRefs);
		if (!isBlank(descriptionFromOneOf))
		{
			return descriptionFromOneOf;
		}

		final String descriptionFromAnyOf = inferDescriptionFromList(schema.anyOf(), rootSchema, seenRefs);
		if (!isBlank(descriptionFromAnyOf))
		{
			return descriptionFromAnyOf;
		}

		return null;
	}

	private String inferDescriptionFromList(List<Schema> schemas, Schema rootSchema, Map<String, Boolean> seenRefs)
	{
		if (schemas == null)
		{
			return null;
		}

		for (final Schema candidate : schemas)
		{
			final String description = inferDescription(candidate, rootSchema, seenRefs);
			if (!isBlank(description))
			{
				return description;
			}
		}

		return null;
	}

	private String inferDescriptionFromReference(String ref, Schema rootSchema, Map<String, Boolean> seenRefs)
	{
		if (isBlank(ref))
		{
			return null;
		}

		final String localReference = extractLocalDefinitionReference(ref);
		if (isBlank(localReference) || seenRefs.putIfAbsent(localReference, Boolean.TRUE) != null)
		{
			return null;
		}

		if (rootSchema.defs() == null)
		{
			return null;
		}

		final Schema referencedSchema = rootSchema.defs().get(localReference);
		return inferDescription(referencedSchema, rootSchema, seenRefs);
	}

	private String extractLocalDefinitionReference(String ref)
	{
		if (isBlank(ref))
		{
			return null;
		}

		final String trimmedRef = ref.trim();
		if (!trimmedRef.startsWith(PREFIX))
		{
			return null;
		}

		final String definitionName = trimmedRef.substring(PREFIX.length());
		if (isBlank(definitionName) || definitionName.contains("/"))
		{
			return null;
		}

		return definitionName;
	}

	private boolean isBlank(String value)
	{
		return value == null || value.trim().isEmpty();
	}
}
