package com.example.tibco.converter.generator;

import io.swagger.v3.core.util.Yaml31;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Round-trips a generated {@link OpenAPI} through the swagger-parser to catch structural
 * issues such as broken {@code $ref}s, missing required fields, and schema type errors.
 */
public class OasValidator {

    private static final Logger log = LoggerFactory.getLogger(OasValidator.class);

    /**
     * Validates the given {@link OpenAPI} document and returns a list of error/warning messages.
     * An empty list means the document is valid.
     */
    public List<String> validate(OpenAPI api) {
        String yaml;
        try {
            yaml = Yaml31.mapper().writeValueAsString(api);
        } catch (Exception e) {
            log.error("Could not serialize OpenAPI for validation", e);
            return List.of("Serialization failed: " + e.getMessage());
        }

        ParseOptions opts = new ParseOptions();
        opts.setResolve(true);

        SwaggerParseResult result = new OpenAPIV3Parser().readContents(yaml, null, opts);

        List<String> messages = result.getMessages();
        if (messages == null || messages.isEmpty()) {
            log.debug("OAS validation passed");
            return List.of();
        }

        messages.forEach(m -> log.warn("OAS validation: {}", m));
        return List.copyOf(messages);
    }
}
