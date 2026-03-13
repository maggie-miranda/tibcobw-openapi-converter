package com.example.tibco.converter.model;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Represents a single API operation (one HTTP verb + path combination).
 */
@Getter
@Setter
@Builder
public class OperationDefinition {

    private String path;
    private String httpMethod;                                    // GET, POST, PUT, DELETE, PATCH, etc.
    private String operationId;
    private String summary;
    private String description;
    @Builder.Default
    private String requestContentType  = "application/json";     // override to text/xml for SOAP
    @Builder.Default
    private String responseContentType = "application/json";
    private String wsdlOperationName;                            // original WSDL operation name
    @Builder.Default
    private List<String> tags = new ArrayList<>();
    @Builder.Default
    private List<ParameterDefinition> parameters = new ArrayList<>();
    private SchemaDefinition requestBody;
    @Builder.Default
    private Map<Integer, SchemaDefinition> responses = new LinkedHashMap<>(); // status → schema

    public void addTag(String tag)                               { this.tags.add(tag); }
    public void addParameter(ParameterDefinition p)             { this.parameters.add(p); }
    public void addResponse(int status, SchemaDefinition schema) { this.responses.put(status, schema); }
}
