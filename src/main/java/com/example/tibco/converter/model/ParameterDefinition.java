package com.example.tibco.converter.model;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

/**
 * Represents an operation parameter (path, query, header, or cookie).
 */
@Getter
@Setter
@Builder
public class ParameterDefinition {

    public enum In { PATH, QUERY, HEADER, COOKIE }

    private String name;
    private In in;
    private boolean required;
    private String description;
    private SchemaDefinition schema;
}
