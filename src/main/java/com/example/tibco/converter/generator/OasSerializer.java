package com.example.tibco.converter.generator;

import io.swagger.v3.core.util.Json31;
import io.swagger.v3.core.util.Yaml31;
import io.swagger.v3.oas.models.OpenAPI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Serializes a swagger-core {@link OpenAPI} object to YAML or JSON files.
 * Uses the OAS 3.1-aware mappers ({@link Yaml31}, {@link Json31}) from swagger-core
 * to correctly handle 3.1-specific constructs (e.g. {@code type} as an array).
 */
public class OasSerializer {

    private static final Logger log = LoggerFactory.getLogger(OasSerializer.class);

    public void serializeYaml(OpenAPI api, Path outputFile) throws IOException {
        log.debug("Writing YAML: {}", outputFile.getFileName());
        Yaml31.mapper()
              .writerWithDefaultPrettyPrinter()
              .writeValue(outputFile.toFile(), api);
    }

    public void serializeJson(OpenAPI api, Path outputFile) throws IOException {
        log.debug("Writing JSON: {}", outputFile.getFileName());
        Json31.mapper()
              .writerWithDefaultPrettyPrinter()
              .writeValue(outputFile.toFile(), api);
    }
}
