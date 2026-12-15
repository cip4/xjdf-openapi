package org.cip4.xjdf.json.openapi;

import org.cip4.xjdf.json.openapi.model.Schemas;

import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Paths;

public class Main {
    public static void main(String[] args) {
        try {
            convert("2_2");
            convert("2_x");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void convert(String version) {
        URL schemaUri;
        try {
            schemaUri = new URL("https://schema.cip4.org/jdfschema_%s/xjdf.xsd".formatted(version));
        } catch (Exception e) {
            return;
        }

        InputStream xjdfXsd = null;

        // Try to load from remote URL
        try {
            xjdfXsd = schemaUri.openStream();
            System.out.println("Loaded remote XSD from: " + schemaUri);
        } catch (Exception e) {
            // For 2_2: fail silently
            if ("2_2".equals(version)) {
                return;
            }

            // For 2_x: try local fallback
            String localPath = "src/main/resources/xjdf.xsd";
            try {
                if (Files.exists(Paths.get(localPath))) {
                    xjdfXsd = Files.newInputStream(Paths.get(localPath));
                    System.out.println("Failed to load remote XSD for " + version + ", using local fallback from: " + localPath);
                } else {
                    return;
                }
            } catch (Exception ex) {
                return;
            }
        }

        // Load the XJDF XSD resource
        try (InputStream xjdf = xjdfXsd;
             FileOutputStream xjdfOutput = new FileOutputStream("build/resources/main/xjdf_%s.json".formatted(version));
             FileOutputStream xjmfOutput = new FileOutputStream("build/resources/main/xjmf_%s.json".formatted(version));
             FileOutputStream openApiOutput = new FileOutputStream("build/resources/main/xjdf_%s.yml".formatted(version))
        ) {
            if (xjdf == null) {
                return;
            }

            System.out.println("Converting XSD for version " + version + "...");

            // Convert JSON Schema
            JsonSchemaConverter jsonConverter = new JsonSchemaConverter(xjdf);
            Schemas schemas = jsonConverter.convert(xjdfOutput, xjmfOutput);

            // Convert OpenAPI
            OpenApiConverter converter = new OpenApiConverter();
            converter.convert(schemas, openApiOutput);

            System.out.println("Successfully generated output for version " + version);
        } catch (Exception e) {
            // Silently skip on any error
        }

    }

}
