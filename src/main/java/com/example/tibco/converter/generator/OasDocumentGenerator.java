package com.example.tibco.converter.generator;

import com.example.tibco.converter.mapper.OperationMapper;
import com.example.tibco.converter.mapper.SchemaMapper;
import com.example.tibco.converter.model.OperationDefinition;
import com.example.tibco.converter.model.ParseContext;
import com.example.tibco.converter.model.ServiceDefinition;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Assembles a swagger-core {@link OpenAPI} object from a {@link ServiceDefinition}.
 */
public class OasDocumentGenerator {

    private static final Logger log = LoggerFactory.getLogger(OasDocumentGenerator.class);

    private final SchemaMapper schemaMapper;
    private final OperationMapper operationMapper;

    public OasDocumentGenerator() {
        this.schemaMapper = new SchemaMapper();
        this.operationMapper = new OperationMapper(schemaMapper);
    }

    // ── Public API ────────────────────────────────────────────────────────────

    public OpenAPI generate(ServiceDefinition svc, ParseContext ctx) {
        log.debug("Generating OAS document for service '{}'", svc.getName());

        OpenAPI api = new OpenAPI();
        api.openapi("3.1.0");
        api.setInfo(buildInfo(svc));
        api.setServers(buildServers(svc));
        api.setPaths(buildPaths(svc));

        // Components: schemas from the service definition + any in the shared registry
        List<com.example.tibco.converter.model.SchemaDefinition> schemas =
                svc.getSchemas().isEmpty()
                        ? List.copyOf(ctx.getSchemaRegistry().values())
                        : svc.getSchemas();
        Components components = schemaMapper.buildComponents(schemas);
        if (components.getSchemas() != null && !components.getSchemas().isEmpty()) {
            api.setComponents(components);
        }

        return api;
    }

    // ── Builders ──────────────────────────────────────────────────────────────

    private Info buildInfo(ServiceDefinition svc) {
        Info info = new Info();
        info.setTitle(svc.getName());
        info.setVersion(svc.getVersion() != null ? svc.getVersion() : "1.0.0");
        if (svc.getDescription() != null) info.setDescription(svc.getDescription());
        return info;
    }

    private List<Server> buildServers(ServiceDefinition svc) {
        if (svc.getServerUrls() == null || svc.getServerUrls().isEmpty()) {
            return List.of(new Server().url("/").description("Default server"));
        }
        return svc.getServerUrls().stream()
                .map(url -> new Server().url(url))
                .toList();
    }

    private Paths buildPaths(ServiceDefinition svc) {
        Paths paths = new Paths();

        for (OperationDefinition od : svc.getOperations()) {
            if (od.getPath() == null || od.getHttpMethod() == null) {
                log.warn("Skipping operation '{}' — missing path or HTTP method", od.getOperationId());
                continue;
            }

            PathItem pathItem = paths.computeIfAbsent(od.getPath(), k -> new PathItem());
            Operation oasOp = operationMapper.toOasOperation(od);
            setOperationOnPath(pathItem, od.getHttpMethod(), oasOp);
        }

        return paths;
    }

    private static void setOperationOnPath(PathItem pathItem, String method, Operation op) {
        switch (method.toUpperCase()) {
            case "GET"     -> pathItem.setGet(op);
            case "POST"    -> pathItem.setPost(op);
            case "PUT"     -> pathItem.setPut(op);
            case "DELETE"  -> pathItem.setDelete(op);
            case "PATCH"   -> pathItem.setPatch(op);
            case "HEAD"    -> pathItem.setHead(op);
            case "OPTIONS" -> pathItem.setOptions(op);
            case "TRACE"   -> pathItem.setTrace(op);
            default        -> pathItem.setPost(op); // safe fallback
        }
    }
}
