package com.example.tibco.converter.model;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * Format-agnostic representation of a data schema (from XSD complex/simple types).
 */
@Getter
@Setter
@Builder
public class SchemaDefinition {

    public enum SchemaType { OBJECT, ARRAY, STRING, INTEGER, NUMBER, BOOLEAN, ENUM, REF }

    private String name;
    private SchemaType type;
    private String format;                    // e.g. date, date-time, int32, int64
    private String ref;                       // populated when type == REF
    private String namespace;                 // XSD target namespace URI
    private String sourceTypeName;            // original XSD name attribute
    @Builder.Default
    private List<String> enumValues = new ArrayList<>();
    @Builder.Default
    private List<SchemaDefinition> properties = new ArrayList<>();
    @Builder.Default
    private List<String> requiredProperties = new ArrayList<>(); // names of required child fields
    private SchemaDefinition items;           // populated when type == ARRAY
    private boolean required;
    private String description;

    public void addProperty(SchemaDefinition prop) {
        this.properties.add(prop);
        if (prop.isRequired()) this.requiredProperties.add(prop.getName());
    }

    public void addEnumValue(String value) {
        this.enumValues.add(value);
    }
}
