package com.example.tibco.converter.model;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * Top-level internal representation of a service discovered in the Tibco BW project.
 * One ServiceDefinition produces one OAS 3.1 document.
 */
@Getter
@Setter
@Builder
public class ServiceDefinition {

    private String name;
    private String version;
    private String description;
    private String basePath;
    @Builder.Default
    private List<String> serverUrls = new ArrayList<>();
    @Builder.Default
    private List<OperationDefinition> operations = new ArrayList<>();
    @Builder.Default
    private List<SchemaDefinition> schemas = new ArrayList<>();

    public void addServerUrl(String url)             { this.serverUrls.add(url); }
    public void addOperation(OperationDefinition op) { this.operations.add(op); }
    public void addSchema(SchemaDefinition schema)   { this.schemas.add(schema); }
}
