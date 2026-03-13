package com.example.tibco.converter.mapper;

import com.example.tibco.converter.model.SchemaDefinition;
import com.example.tibco.converter.model.SchemaDefinition.SchemaType;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.media.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Maps internal {@link SchemaDefinition} objects to swagger-core OAS 3.1 {@link Schema} instances.
 */
public class SchemaMapper {

    private static final Logger log = LoggerFactory.getLogger(SchemaMapper.class);

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Builds an OAS {@link Components} object from the given top-level schema definitions.
     * Each non-REF schema with a name is registered under {@code components/schemas}.
     */
    public Components buildComponents(List<SchemaDefinition> schemas) {
        Components components = new Components();
        for (SchemaDefinition sd : schemas) {
            if (sd.getName() == null || sd.getType() == SchemaType.REF) continue;
            components.addSchemas(sd.getName(), toOasSchema(sd));
        }
        return components;
    }

    /**
     * Converts a single {@link SchemaDefinition} to the appropriate swagger-core {@link Schema}.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public Schema toOasSchema(SchemaDefinition sd) {
        if (sd == null) return new ObjectSchema();

        return switch (sd.getType()) {
            case OBJECT  -> buildObjectSchema(sd);
            case ARRAY   -> buildArraySchema(sd);
            case STRING  -> buildStringSchema(sd);
            case INTEGER -> buildIntegerSchema(sd);
            case NUMBER  -> buildNumberSchema(sd);
            case BOOLEAN -> new BooleanSchema();
            case ENUM    -> buildEnumSchema(sd);
            case REF     -> buildRefSchema(sd);
        };
    }

    // ── Schema builders ───────────────────────────────────────────────────────

    private Schema buildObjectSchema(SchemaDefinition sd) {
        ObjectSchema schema = new ObjectSchema();
        applyDescription(schema, sd);

        for (SchemaDefinition prop : sd.getProperties()) {
            if (prop.getName() == null) {
                // Anonymous base-type ref (from xs:extension) — use allOf
                schema.addAllOfItem(toOasSchema(prop));
            } else {
                schema.addProperty(prop.getName(), toOasSchema(prop));
            }
        }

        List<String> required = sd.getRequiredProperties();
        if (required != null && !required.isEmpty()) {
            schema.setRequired(required);
        }

        return schema;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Schema buildArraySchema(SchemaDefinition sd) {
        ArraySchema schema = new ArraySchema();
        applyDescription(schema, sd);
        if (sd.getItems() != null) {
            schema.setItems(toOasSchema(sd.getItems()));
        }
        return schema;
    }

    private Schema buildStringSchema(SchemaDefinition sd) {
        StringSchema schema = new StringSchema();
        applyDescription(schema, sd);
        if (sd.getFormat() != null) schema.setFormat(sd.getFormat());
        return schema;
    }

    private Schema buildIntegerSchema(SchemaDefinition sd) {
        IntegerSchema schema = new IntegerSchema();
        applyDescription(schema, sd);
        if (sd.getFormat() != null) schema.setFormat(sd.getFormat());
        return schema;
    }

    private Schema buildNumberSchema(SchemaDefinition sd) {
        NumberSchema schema = new NumberSchema();
        applyDescription(schema, sd);
        if (sd.getFormat() != null) schema.setFormat(sd.getFormat());
        return schema;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Schema buildEnumSchema(SchemaDefinition sd) {
        StringSchema schema = new StringSchema();
        applyDescription(schema, sd);
        if (sd.getEnumValues() != null) {
            sd.getEnumValues().forEach(schema::addEnumItemObject);
        }
        return schema;
    }

    @SuppressWarnings({"rawtypes"})
    private Schema buildRefSchema(SchemaDefinition sd) {
        if (sd.getRef() == null) {
            log.warn("REF schema '{}' has no ref value — falling back to object", sd.getName());
            return new ObjectSchema();
        }
        return new Schema<>().$ref(sd.getRef());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    @SuppressWarnings({"rawtypes"})
    private static void applyDescription(Schema schema, SchemaDefinition sd) {
        if (sd.getDescription() != null) schema.setDescription(sd.getDescription());
    }
}
