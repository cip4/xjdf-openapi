package org.cip4.xjdf.json.openapi;

import java.io.File;
import java.io.FileOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.cip4.jdflib.util.UrlUtil;
import org.cip4.xjdf.json.openapi.model.Schema;
import org.cip4.xjdf.json.openapi.model.Schemas;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaId;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion.VersionFlag;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;

public class JsonSchemaConverterTest
{

	static protected final String sm_dirTestData = getTestDataDir();
	static protected final String sm_dirTestDataTemp = sm_dirTestData + "temp" + File.separator;

	private static final Log log = LogFactory.getLog(JsonSchemaConverterTest.class);

	private static String getTestDataDir()
	{
		return JsonSchemaConverterTest.class.getResource("/data").getPath() + File.separator;

	}

	@Test
	public void generatedXjdfJsonSchemaIsValid()
	{
		final JsonSchemaFactory jsonSchemaFactory = JsonSchemaFactory.getInstance(VersionFlag.V202012);
		final SchemaValidatorsConfig config = SchemaValidatorsConfig.builder().build();
		final JsonSchema schema = jsonSchemaFactory.getSchema(SchemaLocation.of(SchemaId.V202012), config);

		SchemaSingleton.assertValid(schema, SchemaSingleton.xjdfSchema.getSchemaNode());
	}

	@Test
	public void generatedXjmfJsonSchemaIsValid()
	{
		final JsonSchemaFactory jsonSchemaFactory = JsonSchemaFactory.getInstance(VersionFlag.V202012);
		final SchemaValidatorsConfig config = SchemaValidatorsConfig.builder().build();
		final JsonSchema schema = jsonSchemaFactory.getSchema(SchemaLocation.of(SchemaId.V202012), config);

		SchemaSingleton.assertValid(schema, SchemaSingleton.xjmfSchema.getSchemaNode());
	}

	@ParameterizedTest
	@MethodSource("scanForFixtures")
	public void fixturesAreConvertedCorrectly(Path from, Path to) throws Exception
	{
		final JsonSchemaConverter converter = new JsonSchemaConverter(Files.newInputStream(from));
		final Mapper mapper = new Mapper();
		final Object actualModel = converter.convertModel("Root");

		final String string = Files.readString(to).replace("\r\n", "\n").replace("\r", "\n");
		final String yamlString = mapper.toYamlString(actualModel).replace("\r\n", "\n").replace("\r", "\n");

		int i = 0;
		for (final byte b : string.getBytes())
		{
			final byte bb = yamlString.getBytes()[i];
			if (b != bb)
			{
				log.info(i + " '" + (char) b + "'!='" + (char) bb + '\'');
			}
			i++;
		}
		Assertions.assertEquals(string, yamlString);
	}

	public static Stream<Arguments> scanForFixtures() throws Exception
	{
		final Path fixtureDir = Paths.get(JsonSchemaConverterTest.class.getResource("/converter/").toURI());

		return Files.walk(fixtureDir).filter(path -> path.toString().toLowerCase(Locale.getDefault()).endsWith(".xsd"))
				.map(path -> Arguments.of(path, path.resolveSibling(path.getFileName().toString().replace(".xsd", ".yml"))));
	}

	@Test
	void testCPICS() throws Exception
	{
		final URL schemaUri = new URL(UrlUtil.fileToUrl(new File(sm_dirTestData + "xmlschema/ConventionalPrintingICS1.xsd"), false));

		// Load the XJDF XSD resource
		final InputStream xjdfXsd = schemaUri.openStream();
		final String json = sm_dirTestDataTemp + "ConventionalPrintingICS1.json";
		new File(json).getParentFile().mkdirs();
		final FileOutputStream xjdfOutput = new FileOutputStream(json);

		// Convert JSON Schema
		final JsonSchemaConverter jsonConverter = new JsonSchemaConverter(xjdfXsd);
		jsonConverter.convert(xjdfOutput, null);

	}

	@Test
	void substitutionGroupPropertiesPreferSourceDocumentation()
	{
		final String xsd = """
				<?xml version="1.0" encoding="UTF-8"?>
				<xs:schema targetNamespace="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns:xs="http://www.w3.org/2001/XMLSchema"
				           elementFormDefault="qualified"
				           attributeFormDefault="unqualified">
				  <xs:element name="Root">
				    <xs:complexType>
				      <xs:sequence>
				        <xs:element ref="BaseElement"/>
				      </xs:sequence>
				    </xs:complexType>
				  </xs:element>
				  <xs:element abstract="true" name="BaseElement" type="BaseType"/>
				  <xs:complexType name="BaseType"/>

				  <xs:element name="SubElementA" type="SubTypeA" substitutionGroup="BaseElement">
				    <xs:annotation><xs:documentation>Substitution element A documentation.</xs:documentation></xs:annotation>
				  </xs:element>
				  <xs:complexType name="SubTypeA">
				    <xs:sequence>
				      <xs:element name="AValue" type="xs:string"/>
				    </xs:sequence>
				  </xs:complexType>

				  <xs:element name="SubElementB" type="SubTypeB" substitutionGroup="BaseElement"/>
				  <xs:complexType name="SubTypeB">
				    <xs:annotation><xs:documentation>Substitution type B documentation.</xs:documentation></xs:annotation>
				  </xs:complexType>
				</xs:schema>
				""";

		final Schema schema = new JsonSchemaConverter(new ByteArrayInputStream(xsd.getBytes(StandardCharsets.UTF_8))).convertModel("Root");

		Assertions.assertEquals("Substitution element A documentation.", schema.properties().get("SubTypeA").description());
		Assertions.assertEquals("Substitution type B documentation.", schema.properties().get("SubTypeB").description());
	}

	@Test
	void generatedTextAndNamePropertiesReceiveFallbackDescriptions()
	{
		final String xsd = """
				<?xml version="1.0" encoding="UTF-8"?>
				<xs:schema targetNamespace="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns:xs="http://www.w3.org/2001/XMLSchema"
				           elementFormDefault="qualified"
				           attributeFormDefault="unqualified">
				  <xs:element name="Root">
				    <xs:complexType>
				      <xs:sequence>
				        <xs:element name="Choices">
				          <xs:complexType>
				            <xs:choice minOccurs="0" maxOccurs="unbounded">
				              <xs:element ref="OptionA"/>
				              <xs:element ref="OptionB"/>
				            </xs:choice>
				          </xs:complexType>
				        </xs:element>
				        <xs:element name="WithText">
				          <xs:complexType>
				            <xs:simpleContent>
				              <xs:extension base="xs:string"/>
				            </xs:simpleContent>
				          </xs:complexType>
				        </xs:element>
				      </xs:sequence>
				    </xs:complexType>
				  </xs:element>

				  <xs:element name="OptionA"><xs:complexType/></xs:element>
				  <xs:element name="OptionB"><xs:complexType/></xs:element>
				</xs:schema>
				""";

		final Schema schema = new JsonSchemaConverter(new ByteArrayInputStream(xsd.getBytes(StandardCharsets.UTF_8))).convertModel("Root");
		final List<String> missingDescriptions = findMissingPropertyDescriptions(schema);

		Assertions.assertTrue(
				missingDescriptions.isEmpty(),
				"Generated properties must be described. Missing: " + String.join(", ", missingDescriptions));
	}

	@Test
	void undocumentedPropertyReceivesFallbackDescription() throws Exception
	{
		final Path xsdPath = Paths.get(JsonSchemaConverterTest.class.getResource("/converter/documentation-ref-nested-test.xsd").toURI());
		final JsonSchemaConverter converter = new JsonSchemaConverter(Files.newInputStream(xsdPath));
		final Schema schema = converter.convertModel("Root");

		Assertions.assertEquals(
				"No schema documentation available for 'Undocumented'.",
				schema.properties().get("Undocumented").description());
	}

	@Test
	void builtinQNameTypeDoesNotResolveToLocalTypeDocumentation()
	{
		final String xsd = """
				<?xml version="1.0" encoding="UTF-8"?>
				<xs:schema targetNamespace="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns:xs="http://www.w3.org/2001/XMLSchema"
				           elementFormDefault="qualified"
				           attributeFormDefault="unqualified">
				  <xs:element name="Root">
				    <xs:complexType>
				      <xs:sequence>
				        <xs:element name="BuiltinValue" type="xs:string"/>
				        <xs:element name="LocalValue" type="string"/>
				      </xs:sequence>
				    </xs:complexType>
				  </xs:element>
				  <xs:complexType name="string">
				    <xs:annotation><xs:documentation>Documentation from local type named string.</xs:documentation></xs:annotation>
				  </xs:complexType>
				</xs:schema>
				""";

		final Schema schema = new JsonSchemaConverter(new ByteArrayInputStream(xsd.getBytes(StandardCharsets.UTF_8))).convertModel("Root");

		Assertions.assertEquals(
				"No schema documentation available for 'BuiltinValue'.",
				schema.properties().get("BuiltinValue").description());
		Assertions.assertEquals(
				"Documentation from local type named string.",
				schema.properties().get("LocalValue").description());
	}

	@Test
	void foreignNamespaceElementReferenceDoesNotUseLocalElementDocumentation() throws Exception
	{
		final String xsd = """
				<?xml version="1.0" encoding="UTF-8"?>
				<xs:schema targetNamespace="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns:xs="http://www.w3.org/2001/XMLSchema"
				           xmlns:ext="http://example.com/external"
				           elementFormDefault="qualified"
				           attributeFormDefault="unqualified">
				  <xs:element name="Root">
				    <xs:complexType>
				      <xs:sequence>
				        <xs:element ref="ext:Shared"/>
				      </xs:sequence>
				    </xs:complexType>
				  </xs:element>
				  <xs:element name="Shared">
				    <xs:annotation><xs:documentation>Local Shared documentation.</xs:documentation></xs:annotation>
				  </xs:element>
				</xs:schema>
				""";

		final SchemaReader reader = new SchemaReader();
		final Document doc = reader.readXml(new ByteArrayInputStream(xsd.getBytes(StandardCharsets.UTF_8)));
		final XPath xPath = reader.getXPath();
		final DocumentationExtractor extractor = new DocumentationExtractor(xPath);
		final Node localRefNode = (Node) xPath.evaluate(
				"/xs:schema/xs:element[@name='Root']//xs:element[@ref='ext:Shared']",
				doc,
				XPathConstants.NODE);

		Assertions.assertNotNull(localRefNode, "Expected to resolve local ref node in test fixture.");
		Assertions.assertNull(extractor.extractReferencedElementDocumentation("ext:Shared", localRefNode));
	}

	@Test
	void unprefixedTypeQNameResolvesToTargetNamespaceTypeDocumentation() throws Exception
	{
		final String xsd = """
				<?xml version="1.0" encoding="UTF-8"?>
				<xs:schema targetNamespace="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns:xs="http://www.w3.org/2001/XMLSchema"
				           elementFormDefault="qualified"
				           attributeFormDefault="unqualified">
				  <xs:element name="Root">
				    <xs:complexType>
				      <xs:sequence>
				        <xs:element name="Value" type="LocalType"/>
				      </xs:sequence>
				    </xs:complexType>
				  </xs:element>
				  <xs:complexType name="LocalType">
				    <xs:annotation><xs:documentation>Local type documentation.</xs:documentation></xs:annotation>
				  </xs:complexType>
				</xs:schema>
				""";

		final SchemaReader reader = new SchemaReader();
		final Document doc = reader.readXml(new ByteArrayInputStream(xsd.getBytes(StandardCharsets.UTF_8)));
		final XPath xPath = reader.getXPath();
		final DocumentationExtractor extractor = new DocumentationExtractor(xPath);
		final Node elementNode = (Node) xPath.evaluate(
				"/xs:schema/xs:element[@name='Root']//xs:element[@name='Value']",
				doc,
				XPathConstants.NODE);

		Assertions.assertNotNull(elementNode, "Expected to resolve local element node in test fixture.");
		Assertions.assertEquals("Local type documentation.", extractor.extractTypeDocumentation("LocalType", elementNode));
	}

	@Test
	void unprefixedTypeQNameDoesNotResolveWhenDefaultNamespaceDiffersFromTargetNamespace() throws Exception
	{
		final String xsd = """
				<?xml version="1.0" encoding="UTF-8"?>
				<xs:schema targetNamespace="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns:xs="http://www.w3.org/2001/XMLSchema"
				           elementFormDefault="qualified"
				           attributeFormDefault="unqualified">
				  <xs:element name="Root">
				    <xs:complexType>
				      <xs:sequence>
				        <xs:element name="Value" type="LocalType" xmlns="http://example.com/external"/>
				      </xs:sequence>
				    </xs:complexType>
				  </xs:element>
				  <xs:complexType name="LocalType">
				    <xs:annotation><xs:documentation>Local type documentation.</xs:documentation></xs:annotation>
				  </xs:complexType>
				</xs:schema>
				""";

		final SchemaReader reader = new SchemaReader();
		final Document doc = reader.readXml(new ByteArrayInputStream(xsd.getBytes(StandardCharsets.UTF_8)));
		final XPath xPath = reader.getXPath();
		final DocumentationExtractor extractor = new DocumentationExtractor(xPath);
		final Node elementNode = (Node) xPath.evaluate(
				"/xs:schema/xs:element[@name='Root']//xs:element[@name='Value']",
				doc,
				XPathConstants.NODE);

		Assertions.assertNotNull(elementNode, "Expected to resolve local element node in test fixture.");
		Assertions.assertNull(extractor.extractTypeDocumentation("LocalType", elementNode));
	}

	@Test
	void unprefixedElementReferenceDoesNotResolveWhenDefaultNamespaceDiffersFromTargetNamespace() throws Exception
	{
		final String xsd = """
				<?xml version="1.0" encoding="UTF-8"?>
				<xs:schema targetNamespace="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns:xs="http://www.w3.org/2001/XMLSchema"
				           elementFormDefault="qualified"
				           attributeFormDefault="unqualified">
				  <xs:element name="Root">
				    <xs:complexType>
				      <xs:sequence>
				        <xs:element ref="Shared" xmlns="http://example.com/external"/>
				      </xs:sequence>
				    </xs:complexType>
				  </xs:element>
				  <xs:element name="Shared">
				    <xs:annotation><xs:documentation>Local Shared documentation.</xs:documentation></xs:annotation>
				  </xs:element>
				</xs:schema>
				""";

		final SchemaReader reader = new SchemaReader();
		final Document doc = reader.readXml(new ByteArrayInputStream(xsd.getBytes(StandardCharsets.UTF_8)));
		final XPath xPath = reader.getXPath();
		final DocumentationExtractor extractor = new DocumentationExtractor(xPath);
		final Node localRefNode = (Node) xPath.evaluate(
				"/xs:schema/xs:element[@name='Root']//xs:element[@ref='Shared']",
				doc,
				XPathConstants.NODE);

		Assertions.assertNotNull(localRefNode, "Expected to resolve local ref node in test fixture.");
		Assertions.assertNull(extractor.extractReferencedElementDocumentation("Shared", localRefNode));
	}

	@Test
	void referencedElementTypeQNameUsesReferencedElementNamespaceContext() throws Exception
	{
		final String xsd = """
				<?xml version="1.0" encoding="UTF-8"?>
				<xs:schema targetNamespace="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns:xs="http://www.w3.org/2001/XMLSchema"
				           xmlns:tns="http://www.CIP4.org/JDFSchema_2_0"
				           elementFormDefault="qualified"
				           attributeFormDefault="unqualified">
				  <xs:element name="Root">
				    <xs:complexType>
				      <xs:sequence>
				        <xs:element ref="tns:Shared" xmlns="http://example.com/external"/>
				      </xs:sequence>
				    </xs:complexType>
				  </xs:element>
				  <xs:element name="Shared" type="SharedType"/>
				  <xs:complexType name="SharedType">
				    <xs:annotation><xs:documentation>Shared type documentation.</xs:documentation></xs:annotation>
				  </xs:complexType>
				</xs:schema>
				""";

		final SchemaReader reader = new SchemaReader();
		final Document doc = reader.readXml(new ByteArrayInputStream(xsd.getBytes(StandardCharsets.UTF_8)));
		final XPath xPath = reader.getXPath();
		final DocumentationExtractor extractor = new DocumentationExtractor(xPath);
		final Node localRefNode = (Node) xPath.evaluate(
				"/xs:schema/xs:element[@name='Root']//xs:element[@ref='tns:Shared']",
				doc,
				XPathConstants.NODE);

		Assertions.assertNotNull(localRefNode, "Expected to resolve local ref node in test fixture.");
		Assertions.assertEquals(
				"Shared type documentation.",
				extractor.extractReferencedElementDocumentation("tns:Shared", localRefNode));
	}

	@Test
	void externalRefDoesNotReuseLocalDefinitionDescription()
	{
		final String xsd = """
				<?xml version="1.0" encoding="UTF-8"?>
				<xs:schema targetNamespace="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns:xs="http://www.w3.org/2001/XMLSchema"
				           elementFormDefault="qualified"
				           attributeFormDefault="unqualified">
				  <xs:element name="Root">
				    <xs:complexType>
				      <xs:sequence>
				        <xs:element name="ExternalProp" type="ExternalType"/>
				        <xs:element name="LocalProp" type="LocalType"/>
				      </xs:sequence>
				    </xs:complexType>
				  </xs:element>
				  <xs:complexType name="LocalType">
				    <xs:annotation><xs:documentation>Local type documentation.</xs:documentation></xs:annotation>
				  </xs:complexType>
				</xs:schema>
				""";

		final Map<String, String> referencedTypes = Map.of(
				"ExternalType",
				"https://example.com/external-schema.json#/$defs/LocalType");

		final Schema schema = new JsonSchemaConverter(new ByteArrayInputStream(xsd.getBytes(StandardCharsets.UTF_8)))
				.convertModel("Root", referencedTypes);

		Assertions.assertEquals("Local type documentation.", schema.properties().get("LocalProp").description());
		Assertions.assertEquals(
				"No schema documentation available for 'ExternalProp'.",
				schema.properties().get("ExternalProp").description());
	}

	@Test
	void repeatedNamedTypePropertyUsesItemsDocumentation()
	{
		final String xsd = """
				<?xml version="1.0" encoding="UTF-8"?>
				<xs:schema targetNamespace="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns="http://www.CIP4.org/JDFSchema_2_0"
				           xmlns:xs="http://www.w3.org/2001/XMLSchema"
				           elementFormDefault="qualified"
				           attributeFormDefault="unqualified">
				  <xs:element name="Root">
				    <xs:complexType>
				      <xs:sequence>
				        <xs:element name="Entries" type="EntryType" minOccurs="0" maxOccurs="unbounded"/>
				      </xs:sequence>
				    </xs:complexType>
				  </xs:element>
				  <xs:complexType name="EntryType">
				    <xs:annotation><xs:documentation>Entry type documentation.</xs:documentation></xs:annotation>
				  </xs:complexType>
				</xs:schema>
				""";

		final Schema schema = new JsonSchemaConverter(new ByteArrayInputStream(xsd.getBytes(StandardCharsets.UTF_8))).convertModel("Root");

		Assertions.assertEquals("Entry type documentation.", schema.properties().get("Entries").description());
	}

	@Test
	void localXjdfAndXjmfConversionHasNoMissingPropertyDescriptionsRecursively() throws Exception
	{
		try (InputStream xjdfXsd = JsonSchemaConverterTest.class.getResourceAsStream("/xjdf.xsd");
		     ByteArrayOutputStream xjdfOutput = new ByteArrayOutputStream();
		     ByteArrayOutputStream xjmfOutput = new ByteArrayOutputStream())
		{
			Assertions.assertNotNull(xjdfXsd, "Missing test resource '/xjdf.xsd'.");

			final JsonSchemaConverter converter = new JsonSchemaConverter(xjdfXsd);
			final Schemas schemas = converter.convert(xjdfOutput, xjmfOutput);

			for (final Map.Entry<String, Schema> entry : schemas.entrySet())
			{
				final List<String> missingDescriptions = findMissingPropertyDescriptions(entry.getValue());
				Assertions.assertTrue(
						missingDescriptions.isEmpty(),
						() -> entry.getKey() + " has missing descriptions: " + String.join(", ", missingDescriptions));
			}
		}
	}

	@Test
	void generatedXjdfAndXjmfJsonHaveNoDanglingRefs() throws Exception
	{
		try (InputStream xjdfXsd = JsonSchemaConverterTest.class.getResourceAsStream("/xjdf.xsd");
		     ByteArrayOutputStream xjdfOutput = new ByteArrayOutputStream();
		     ByteArrayOutputStream xjmfOutput = new ByteArrayOutputStream())
		{
			Assertions.assertNotNull(xjdfXsd, "Missing test resource '/xjdf.xsd'.");

			final JsonSchemaConverter converter = new JsonSchemaConverter(xjdfXsd);
			converter.convert(xjdfOutput, xjmfOutput);

			final ObjectMapper mapper = new ObjectMapper();
			final JsonNode xjdfJson = mapper.readTree(xjdfOutput.toByteArray());
			final JsonNode xjmfJson = mapper.readTree(xjmfOutput.toByteArray());

			final Map<String, JsonNode> documentsById = new HashMap<>();
			registerSchemaDocument(documentsById, JsonSchemaConverter.XJDF_SCHEMA, xjdfJson);
			registerSchemaDocument(documentsById, JsonSchemaConverter.XJMF_SCHEMA, xjmfJson);

			final List<String> danglingRefs = new ArrayList<>();
			collectDanglingRefs(xjdfJson, "$", xjdfJson, "XJDF", documentsById, danglingRefs);
			collectDanglingRefs(xjmfJson, "$", xjmfJson, "XJMF", documentsById, danglingRefs);

			Assertions.assertTrue(
					danglingRefs.isEmpty(),
					"Dangling $ref values detected:\n" + String.join("\n", danglingRefs));
		}
	}

	private static void registerSchemaDocument(Map<String, JsonNode> documentsById, String expectedId, JsonNode document)
	{
		documentsById.put(expectedId, document);
		final JsonNode idNode = document.get("$id");
		if (idNode != null && !isBlank(idNode.asText()))
		{
			documentsById.put(idNode.asText(), document);
		}
	}

	private static void collectDanglingRefs(JsonNode node, String path, JsonNode currentDocument, String documentName, Map<String, JsonNode> documentsById, List<String> danglingRefs)
	{
		if (node == null)
		{
			return;
		}

		if (node.isObject())
		{
			final JsonNode refNode = node.get("$ref");
			if (refNode != null && refNode.isTextual())
			{
				validateRef(refNode.asText(), path, currentDocument, documentName, documentsById, danglingRefs);
			}

			final Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
			while (fields.hasNext())
			{
				final Map.Entry<String, JsonNode> field = fields.next();
				collectDanglingRefs(field.getValue(), path + "." + field.getKey(), currentDocument, documentName, documentsById, danglingRefs);
			}
		}
		else if (node.isArray())
		{
			for (int i = 0; i < node.size(); i++)
			{
				collectDanglingRefs(node.get(i), path + "[" + i + "]", currentDocument, documentName, documentsById, danglingRefs);
			}
		}
	}

	private static void validateRef(String ref, String path, JsonNode currentDocument, String documentName, Map<String, JsonNode> documentsById, List<String> danglingRefs)
	{
		final int hashIndex = ref.indexOf('#');
		final String targetDocumentId = hashIndex >= 0 ? ref.substring(0, hashIndex) : ref;
		final String fragment = hashIndex >= 0 ? ref.substring(hashIndex + 1) : "";

		final JsonNode targetDocument = isBlank(targetDocumentId) ? currentDocument : documentsById.get(targetDocumentId);
		if (targetDocument == null)
		{
			danglingRefs.add(documentName + " " + path + " -> " + ref + " (missing target document)");
			return;
		}

		if (fragment.isEmpty())
		{
			return;
		}

		final JsonNode targetNode = fragment.startsWith("/") ? targetDocument.at(fragment) : null;
		if (targetNode == null || targetNode.isMissingNode())
		{
			danglingRefs.add(documentName + " " + path + " -> " + ref + " (missing target location)");
		}
	}

	private static List<String> findMissingPropertyDescriptions(Schema schema)
	{
		final List<String> missingDescriptions = new ArrayList<>();
		final Set<Schema> visited = Collections.newSetFromMap(new IdentityHashMap<>());
		collectMissingPropertyDescriptions(schema, "$", missingDescriptions, visited);
		return missingDescriptions;
	}

	private static void collectMissingPropertyDescriptions(Schema schema, String path, List<String> missingDescriptions, Set<Schema> visited)
	{
		if (schema == null || !visited.add(schema))
		{
			return;
		}

		if (schema.properties() != null)
		{
			for (final Map.Entry<String, Schema> property : schema.properties().entrySet())
			{
				final String propertyPath = path + ".properties." + property.getKey();
				final Schema propertySchema = property.getValue();
				if (propertySchema == null || isBlank(propertySchema.description()))
				{
					missingDescriptions.add(propertyPath);
				}
				collectMissingPropertyDescriptions(propertySchema, propertyPath, missingDescriptions, visited);
			}
		}

		collectMissingPropertyDescriptions(schema.items(), path + ".items", missingDescriptions, visited);
		collectMissingPropertyDescriptions(schema.not(), path + ".not", missingDescriptions, visited);
		collectMissingPropertyDescriptions(schema.allOf(), path + ".allOf", missingDescriptions, visited);
		collectMissingPropertyDescriptions(schema.oneOf(), path + ".oneOf", missingDescriptions, visited);
		collectMissingPropertyDescriptions(schema.anyOf(), path + ".anyOf", missingDescriptions, visited);

		if (schema.defs() != null)
		{
			for (final Map.Entry<String, Schema> def : schema.defs().entrySet())
			{
				collectMissingPropertyDescriptions(def.getValue(), path + ".$defs." + def.getKey(), missingDescriptions, visited);
			}
		}
	}

	private static void collectMissingPropertyDescriptions(List<Schema> schemas, String path, List<String> missingDescriptions, Set<Schema> visited)
	{
		if (schemas == null)
		{
			return;
		}

		for (int i = 0; i < schemas.size(); i++)
		{
			collectMissingPropertyDescriptions(schemas.get(i), path + "[" + i + "]", missingDescriptions, visited);
		}
	}

	private static boolean isBlank(String value)
	{
		return value == null || value.trim().isEmpty();
	}

}
