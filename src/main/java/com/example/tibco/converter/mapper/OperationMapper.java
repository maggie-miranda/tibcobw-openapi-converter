package com.example.tibco.converter.mapper;

import com.example.tibco.converter.model.OperationDefinition;
import com.example.tibco.converter.model.ParameterDefinition;
import com.example.tibco.converter.model.SchemaDefinition;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

import java.util.Map;

/**
 * Maps internal {@link OperationDefinition} objects to swagger-core OAS 3.1 {@link Operation}s.
 */
public class OperationMapper {

    private final SchemaMapper schemaMapper;

    public OperationMapper(SchemaMapper schemaMapper) {
        this.schemaMapper = schemaMapper;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    public Operation toOasOperation(OperationDefinition od) {
        Operation op = new Operation();

        op.setOperationId(od.getOperationId());
        op.setSummary(od.getSummary());
        op.setDescription(od.getDescription());

        if (od.getTags() != null && !od.getTags().isEmpty()) {
            op.setTags(od.getTags());
        }

        // Parameters
        for (ParameterDefinition pd : od.getParameters()) {
            op.addParametersItem(toOasParameter(pd));
        }

        // Request body
        if (od.getRequestBody() != null) {
            op.setRequestBody(buildRequestBody(od.getRequestBody(), od.getRequestContentType()));
        }

        // Responses
        op.setResponses(buildResponses(od));

        return op;
    }

    // ── Parameter mapping ─────────────────────────────────────────────────────

    public Parameter toOasParameter(ParameterDefinition pd) {
        Parameter param = new Parameter();
        param.setName(pd.getName());
        param.setIn(pd.getIn().name().toLowerCase());
        param.setRequired(pd.isRequired());
        if (pd.getDescription() != null) param.setDescription(pd.getDescription());
        if (pd.getSchema() != null) param.setSchema(schemaMapper.toOasSchema(pd.getSchema()));
        return param;
    }

    // ── Request body ──────────────────────────────────────────────────────────

    private RequestBody buildRequestBody(SchemaDefinition schema, String contentType) {
        MediaType mediaType = new MediaType();
        mediaType.setSchema(schemaMapper.toOasSchema(schema));

        Content content = new Content();
        content.addMediaType(contentType, mediaType);

        return new RequestBody().content(content);
    }

    // ── Responses ─────────────────────────────────────────────────────────────

    private ApiResponses buildResponses(OperationDefinition od) {
        ApiResponses responses = new ApiResponses();

        for (Map.Entry<Integer, SchemaDefinition> entry : od.getResponses().entrySet()) {
            MediaType mediaType = new MediaType();
            mediaType.setSchema(schemaMapper.toOasSchema(entry.getValue()));

            Content content = new Content();
            content.addMediaType(od.getResponseContentType(), mediaType);

            ApiResponse apiResponse = new ApiResponse()
                    .description(defaultDescription(entry.getKey()))
                    .content(content);

            responses.addApiResponse(String.valueOf(entry.getKey()), apiResponse);
        }

        // Always add a default error response
        responses.addApiResponse("default",
                new ApiResponse().description("Unexpected error"));

        return responses;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static String defaultDescription(int statusCode) {
        return switch (statusCode) {
            case 200 -> "Successful response";
            case 201 -> "Created";
            case 204 -> "No content";
            case 400 -> "Bad request";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "Not found";
            case 500 -> "Internal server error";
            default  -> "Response " + statusCode;
        };
    }
}
