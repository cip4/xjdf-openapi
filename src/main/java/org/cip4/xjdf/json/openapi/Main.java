package org.cip4.xjdf.json.openapi;

import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.cip4.xjdf.json.openapi.model.Schemas;

public class Main
{
	public static void main(String[] args)
	{
		try
		{
			convert("2_2");
			convert("2_x");
		}
		catch (final Exception e)
		{
			e.printStackTrace();
		}
	}

	private static void convert(String version)
	{
		URL schemaUri;
		try
		{
			schemaUri = new URL("https://schema.cip4.org/jdfschema_%s/xjdf.xsd".formatted(version));
		}
		catch (final Exception e)
		{
			return;
		}

		InputStream xjdfXsd = null;

		// Try to load from remote URL
		try
		{
			xjdfXsd = schemaUri.openStream();
			System.out.println("Loaded remote XSD from: " + schemaUri);
		}
		catch (final Exception e)
		{
			// For 2_2: fail silently
			if ("2_2".equals(version))
			{
				return;
			}

			// For 2_x: try local fallback
			final String localPath = "src/main/resources/xjdf.xsd";
			try
			{
				if (Files.exists(Paths.get(localPath)))
				{
					xjdfXsd = Files.newInputStream(Paths.get(localPath));
					System.out.println("Failed to load remote XSD for " + version + ", using local fallback from: " + localPath);
				}
				else
				{
					return;
				}
			}
			catch (final Exception ex)
			{
				return;
			}
		}

		// Load the XJDF XSD resource
		try (InputStream xjdf = xjdfXsd;
				FileOutputStream xjdfOutput = new FileOutputStream("build/resources/main/xjdf_%s.json".formatted(version));
				FileOutputStream xjmfOutput = new FileOutputStream("build/resources/main/xjmf_%s.json".formatted(version));
				FileOutputStream openApiOutput = new FileOutputStream("build/resources/main/xjdf_%s.yml".formatted(version)))
		{
			if (xjdf == null)
			{
				return;
			}

			System.out.println("Converting XSD for version " + version + "...");

			// Convert JSON Schema
			final JsonSchemaConverter jsonConverter = new JsonSchemaConverter(xjdf);
			final Schemas schemas = jsonConverter.convert(xjdfOutput, xjmfOutput);
			System.out.println("Converting OpenAPI for version " + version + "...");

			// Convert OpenAPI
			final OpenApiConverter converter = new OpenApiConverter();
			converter.convert(schemas, openApiOutput);

			System.out.println("Successfully generated output for version " + version);
		}
		catch (final Exception e)
		{
			// Silently skip on any error
		}

	}

}
