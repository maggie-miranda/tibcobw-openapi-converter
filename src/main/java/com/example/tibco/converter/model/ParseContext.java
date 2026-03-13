package com.example.tibco.converter.model;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared context passed through the parsing pipeline.
 * Parsers must be run in order: XsdParser first, then WsdlParser, then BwProcessParser,
 * so that each stage can resolve references registered by earlier stages.
 */
public class ParseContext {

    /** namespace+localName (e.g. "http://example.com/types:OrderType") → SchemaDefinition */
    private final Map<String, SchemaDefinition> schemaRegistry = new LinkedHashMap<>();

    /** WSDL service name → file path */
    private final Map<String, Path> wsdlIndex = new LinkedHashMap<>();

    /** XSD target namespace URI → file path */
    private final Map<String, Path> xsdIndex = new LinkedHashMap<>();

    /** Non-fatal issues collected during parsing */
    private final List<String> warnings = new ArrayList<>();

    // ── Schema registry ───────────────────────────────────────────────────────

    /**
     * Registers a schema. Key is "{namespace}localName" when namespace is present,
     * or just "localName" for unqualified types.
     */
    public void registerSchema(SchemaDefinition schema) {
        schemaRegistry.put(schemaKey(schema.getNamespace(), schema.getSourceTypeName()), schema);
    }

    /** Looks up a schema by namespace + local name. Returns null if not found. */
    public SchemaDefinition resolveSchema(String namespace, String localName) {
        SchemaDefinition result = schemaRegistry.get(schemaKey(namespace, localName));
        if (result == null) {
            result = schemaRegistry.get(localName); // fallback: unqualified lookup
        }
        return result;
    }

    public Map<String, SchemaDefinition> getSchemaRegistry() { return schemaRegistry; }

    // ── Index helpers ─────────────────────────────────────────────────────────

    public void indexWsdl(String serviceName, Path path) { wsdlIndex.put(serviceName, path); }
    public Path resolveWsdl(String serviceName)          { return wsdlIndex.get(serviceName); }
    public Map<String, Path> getWsdlIndex()              { return wsdlIndex; }

    public void indexXsd(String namespace, Path path)    { xsdIndex.put(namespace, path); }
    public Path resolveXsd(String namespace)             { return xsdIndex.get(namespace); }
    public Map<String, Path> getXsdIndex()               { return xsdIndex; }

    // ── Warnings ──────────────────────────────────────────────────────────────

    public void warn(String message)             { warnings.add(message); }
    public List<String> getWarnings()            { return warnings; }
    public boolean hasWarnings()                 { return !warnings.isEmpty(); }

    // ── Internal ──────────────────────────────────────────────────────────────

    private static String schemaKey(String namespace, String localName) {
        if (namespace != null && !namespace.isBlank()) {
            return "{" + namespace + "}" + localName;
        }
        return localName;
    }
}
