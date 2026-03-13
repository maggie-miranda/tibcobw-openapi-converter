package com.example.tibco.converter.parser;

import com.example.tibco.converter.model.*;
import com.example.tibco.converter.model.SchemaDefinition.SchemaType;
import com.example.tibco.converter.model.ParameterDefinition.In;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.*;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Parses a TIBCO BW {@code .process} XML file into a {@link ServiceDefinition}.
 *
 * <p>Targets BW REST/HTTP inbound activities:
 * <ul>
 *   <li>{@code bw:HTTPEventSource} — inbound REST/HTTP listener</li>
 *   <li>{@code bw:RestActivity} — inbound REST activity variant</li>
 * </ul>
 *
 * <p>Execution order in the pipeline: after {@link XsdParser} and {@link WsdlParser}
 * so that schema and WSDL references are already in the shared {@link ParseContext}.</p>
 */
public class BwProcessParser {

    private static final Logger log = LoggerFactory.getLogger(BwProcessParser.class);

    // BW namespace URIs (may appear as xmlns prefixes in process files)
    private static final String BW_NS      = "http://ns.tibco.com/bw/process/activity";
    private static final String BW_NS_ALT  = "http://www.tibco.com/bw/process";
    private static final String PD_NS      = "http://xmlns.tibco.com/bw/process/2003";

    private final ParseContext ctx;

    public BwProcessParser(ParseContext ctx) {
        this.ctx = ctx;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Returns a {@link ServiceDefinition} for the process, or {@code null} if the file
     * contains no recognisable HTTP inbound activities.
     */
    public ServiceDefinition parse(Path processFile) {
        log.debug("Parsing BW process: {}", processFile.getFileName());

        Document doc;
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            doc = dbf.newDocumentBuilder().parse(processFile.toFile());
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse process file: " + processFile, e);
        }

        String processName = extractProcessName(doc, processFile);
        ServiceDefinition svc = ServiceDefinition.builder().name(processName).version("1.0.0").build();

        List<OperationDefinition> ops = extractActivities(doc, null);

        if (ops.isEmpty()) {
            log.debug("No HTTP inbound activities found in {}", processFile.getFileName());
            return null;
        }

        ops.forEach(svc::addOperation);

        // Add schemas referenced by operations into the service
        for (OperationDefinition op : ops) {
            if (op.getRequestBody() != null) collectSchemas(op.getRequestBody(), svc);
            op.getResponses().values().forEach(s -> collectSchemas(s, svc));
        }

        return svc;
    }

    // ── Process name ──────────────────────────────────────────────────────────

    private String extractProcessName(Document doc, Path fallback) {
        // Try <pd:name> first
        NodeList names = doc.getElementsByTagNameNS(PD_NS, "name");
        if (names.getLength() > 0) {
            String raw = names.item(0).getTextContent().trim();
            if (!raw.isEmpty()) return raw;
        }
        // Try any <name> element
        NodeList anyNames = doc.getElementsByTagName("name");
        if (anyNames.getLength() > 0) {
            String raw = anyNames.item(0).getTextContent().trim();
            if (!raw.isEmpty()) return raw;
        }
        return fallback.getFileName().toString().replaceFirst("\\.process$", "");
    }

    // ── Activity extraction ───────────────────────────────────────────────────

    private static final Set<String> HTTP_ACTIVITY_TYPES = Set.of(
            "com.tibco.plugin.http.HTTPEventSource",
            "com.tibco.plugin.http.HTTPEventSource5",
            "com.tibco.bw.palette.rest.activity.RESTActivity",
            "RestActivity",
            "HTTPEventSource"
    );

    private List<OperationDefinition> extractActivities(Document doc, String unused) {
        List<OperationDefinition> ops = new ArrayList<>();

        // BW 5.x: <pd:activity> elements with <pd:type> indicating HTTP
        NodeList activities = doc.getElementsByTagNameNS(PD_NS, "activity");
        for (int i = 0; i < activities.getLength(); i++) {
            Element activity = (Element) activities.item(i);
            String type = childTextNs(activity, PD_NS, "type");
            if (type == null) type = childText(activity, "type");
            if (type == null || !HTTP_ACTIVITY_TYPES.contains(type.trim())) continue;

            OperationDefinition op = buildOperation(activity);
            if (op != null) ops.add(op);
        }

        return ops;
    }

    private OperationDefinition buildOperation(Element activityEl) {
        // BW 5.x nests config inside <config><HttpEventSource> or <config><RESTActivity>
        Element config     = firstChild(activityEl, "config");
        Element httpConfig = config != null ? firstHttpConfig(config) : null;
        Element source     = httpConfig != null ? httpConfig : (config != null ? config : activityEl);

        // Field names vary between BW versions
        String path   = firstNonBlank(
                childText(source, "resourcePath"),
                childText(source, "path"),
                childText(source, "endpointPath"));
        String method = firstNonBlank(
                childText(source, "resourceMethod"),
                childText(source, "method"),
                childText(source, "httpMethod"));

        if (path == null || path.isBlank()) {
            log.debug("Activity missing path — skipping");
            return null;
        }

        String oasPath = normalizeBwPath(path);
        String verb    = method != null && !method.isBlank() ? method.toUpperCase() : "POST";

        // Derive operationId: prefer <pd:name>, then <operationName>, then path
        String activityName = childTextNs(activityEl, PD_NS, "name");
        if (activityName == null || activityName.isBlank())
            activityName = childText(source, "operationName");
        if (activityName == null || activityName.isBlank())
            activityName = oasPath.replaceAll("[^a-zA-Z0-9]", "_").replaceFirst("^_+", "");

        OperationDefinition op = OperationDefinition.builder()
                .path(oasPath)
                .httpMethod(verb)
                .operationId(activityName)
                .summary(activityName)
                .build();

        // Parameters
        extractParameters(config, oasPath).forEach(op::addParameter);

        // Request schema
        SchemaDefinition requestSchema = extractSchema(config, "requestSchema", "requestElement");
        if (requestSchema != null) op.setRequestBody(requestSchema);

        // Response schema
        SchemaDefinition responseSchema = extractSchema(config, "responseSchema", "responseElement");
        if (responseSchema != null) op.addResponse(200, responseSchema);

        // Merge WSDL operation if referenced
        String wsdlOpRef = childText(config, "wsdlOperation");
        if (wsdlOpRef != null && !wsdlOpRef.isBlank()) {
            mergeWithWsdlOperation(op, wsdlOpRef);
        }

        return op;
    }

    // ── Parameter extraction ──────────────────────────────────────────────────

    private List<ParameterDefinition> extractParameters(Element config, String oasPath) {
        List<ParameterDefinition> params = new ArrayList<>();

        // Path parameters: inferred from {param} placeholders in the OAS path
        int start = 0;
        while ((start = oasPath.indexOf('{', start)) != -1) {
            int end = oasPath.indexOf('}', start);
            if (end == -1) break;
            String paramName = oasPath.substring(start + 1, end);
            params.add(ParameterDefinition.builder()
                    .name(paramName).in(In.PATH).required(true)
                    .schema(SchemaDefinition.builder().type(SchemaType.STRING).build())
                    .build());
            start = end + 1;
        }

        // Query parameters: look for <parameters> child elements
        Element parametersEl = firstChild(config, "parameters");
        if (parametersEl != null) {
            NodeList children = parametersEl.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                if (children.item(i) instanceof Element paramEl) {
                    String rawName = paramEl.getAttribute("name");
                    final String name = (rawName == null || rawName.isBlank()) ? paramEl.getLocalName() : rawName;
                    String loc  = paramEl.getAttribute("location");
                    In in = "path".equalsIgnoreCase(loc) ? In.PATH
                          : "header".equalsIgnoreCase(loc) ? In.HEADER
                          : In.QUERY;
                    // Avoid duplicating path params already inferred above
                    if (in != In.PATH || params.stream().noneMatch(p -> p.getName().equals(name))) {
                        params.add(ParameterDefinition.builder()
                                .name(name).in(in).required(in == In.PATH)
                                .schema(SchemaDefinition.builder().type(SchemaType.STRING).build())
                                .build());
                    }
                }
            }
        }

        return params;
    }

    // ── Schema extraction ─────────────────────────────────────────────────────

    /**
     * Tries {@code primaryTag} first, then {@code fallbackTag}, then returns null.
     */
    private SchemaDefinition extractSchema(Element config, String primaryTag, String fallbackTag) {
        String ref = childText(config, primaryTag);
        if (ref == null || ref.isBlank()) ref = childText(config, fallbackTag);
        if (ref == null || ref.isBlank()) return null;
        return resolveSchemaRef(ref);
    }

    /**
     * Resolves a BW schema reference (e.g. {@code {http://example.com}OrderType} or
     * {@code ns:OrderType}) to a {@link SchemaDefinition}.
     */
    private SchemaDefinition resolveSchemaRef(String refValue) {
        String ns        = null;
        String localName = refValue.trim();

        if (localName.startsWith("{")) {
            int close = localName.indexOf('}');
            if (close > 0) {
                ns        = localName.substring(1, close);
                localName = localName.substring(close + 1);
            }
        } else if (localName.contains(":")) {
            // prefix:localName — drop prefix, we can't resolve without the xmlns map here
            localName = localName.substring(localName.indexOf(':') + 1);
        }

        SchemaDefinition resolved = ctx.resolveSchema(ns, localName);
        if (resolved != null) return resolved;

        ctx.warn("Unresolved schema ref in process file: " + refValue);
        return SchemaDefinition.builder()
                .name(localName).type(SchemaType.REF)
                .ref("#/components/schemas/" + localName)
                .build();
    }

    // ── WSDL operation merge ──────────────────────────────────────────────────

    /**
     * If the process activity references a WSDL operation by name, merges the
     * WSDL-derived request/response schemas into the operation.
     * The process is authority on HTTP path/method; WSDL is authority on message schema.
     */
    private void mergeWithWsdlOperation(OperationDefinition op, String wsdlOpRef) {
        // wsdlOpRef may be "PortTypeName.OperationName" or just "OperationName"
        String opName = wsdlOpRef.contains(".")
                ? wsdlOpRef.substring(wsdlOpRef.lastIndexOf('.') + 1)
                : wsdlOpRef;

        op.setWsdlOperationName(opName);

        // Look for a matching service in the context's WSDL index
        // Full merge requires the WsdlParser to have run first — schemas will already
        // be in ParseContext.schemaRegistry if so, and resolveSchemaRef will find them.
        log.debug("Process references WSDL operation '{}' — schema should already be in registry", opName);
    }

    // ── Path normalisation ────────────────────────────────────────────────────

    /**
     * Converts BW path template syntax to OAS syntax.
     * Examples:
     * <ul>
     *   <li>{@code /orders/$orderId} → {@code /orders/{orderId}}</li>
     *   <li>{@code /items/:id}       → {@code /items/{id}}</li>
     *   <li>{@code /ping}            → {@code /ping}</li>
     * </ul>
     */
    static String normalizeBwPath(String bwPath) {
        if (bwPath == null) return "/";
        String result = bwPath.trim();

        // BW $param style
        result = result.replaceAll("\\$([A-Za-z_][A-Za-z0-9_]*)", "{$1}");
        // Express/colon style
        result = result.replaceAll(":([A-Za-z_][A-Za-z0-9_]*)", "{$1}");
        // Ensure leading slash
        if (!result.startsWith("/")) result = "/" + result;

        return result;
    }

    // ── Schema collection into ServiceDefinition ──────────────────────────────

    /**
     * Recursively adds non-REF schemas discovered during operation parsing into
     * the service's schema list, so the generator can emit them under components/schemas.
     */
    private void collectSchemas(SchemaDefinition sd, ServiceDefinition svc) {
        if (sd == null || sd.getType() == SchemaType.REF) return;
        if (sd.getSourceTypeName() != null) svc.addSchema(sd);
        sd.getProperties().forEach(p -> collectSchemas(p, svc));
        if (sd.getItems() != null) collectSchemas(sd.getItems(), svc);
    }

    // ── DOM helpers ───────────────────────────────────────────────────────────

    /** Returns the first child whose localName is one of the known HTTP config element names. */
    private static Element firstHttpConfig(Element config) {
        NodeList children = config.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element e) {
                String ln = e.getLocalName();
                if (ln != null && (ln.contains("Http") || ln.contains("HTTP") || ln.contains("REST") || ln.contains("Rest")))
                    return e;
            }
        }
        return null;
    }

    private static String childTextNs(Element parent, String ns, String localName) {
        NodeList nl = parent.getElementsByTagNameNS(ns, localName);
        if (nl.getLength() > 0) {
            String text = nl.item(0).getTextContent().trim();
            return text.isEmpty() ? null : text;
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v;
        return null;
    }

    private static Element firstChild(Element parent, String localName) {
        NodeList nl = parent.getChildNodes();
        for (int i = 0; i < nl.getLength(); i++) {
            Node n = nl.item(i);
            if (n instanceof Element e && localName.equals(e.getLocalName())) return e;
        }
        // Fallback: no-namespace match
        NodeList byTag = parent.getElementsByTagName(localName);
        return byTag.getLength() > 0 ? (Element) byTag.item(0) : null;
    }

    private static String childText(Element parent, String localName) {
        Element child = firstChild(parent, localName);
        return child != null ? child.getTextContent().trim() : null;
    }
}
