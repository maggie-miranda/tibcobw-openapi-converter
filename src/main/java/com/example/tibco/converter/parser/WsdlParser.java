package com.example.tibco.converter.parser;

import com.example.tibco.converter.model.*;
import com.example.tibco.converter.model.SchemaDefinition.SchemaType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.wsdl.*;
import javax.wsdl.extensions.ExtensibilityElement;
import javax.wsdl.extensions.http.HTTPAddress;
import javax.wsdl.extensions.http.HTTPBinding;
import javax.wsdl.extensions.http.HTTPOperation;
import javax.wsdl.extensions.soap.SOAPAddress;
import javax.wsdl.extensions.soap.SOAPBinding;
import javax.wsdl.extensions.soap12.SOAP12Address;
import javax.wsdl.extensions.soap12.SOAP12Binding;
import javax.wsdl.factory.WSDLFactory;
import javax.xml.namespace.QName;
import java.nio.file.Path;
import java.util.*;

/**
 * Parses a WSDL 1.1 file into a {@link ServiceDefinition} using wsdl4j.
 *
 * <p>Execution order in the pipeline: after {@link XsdParser} so that inline WSDL
 * {@code <types>} schemas are registered into the shared {@link ParseContext}.</p>
 */
public class WsdlParser {

    private static final Logger log = LoggerFactory.getLogger(WsdlParser.class);

    private static final String WSDL2_NS = "http://www.w3.org/ns/wsdl";

    private final ParseContext ctx;

    public WsdlParser(ParseContext ctx) {
        this.ctx = ctx;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    public ServiceDefinition parse(Path wsdlFile) {
        log.debug("Parsing WSDL: {}", wsdlFile.getFileName());

        Definition def;
        try {
            WSDLFactory factory = WSDLFactory.newInstance();
            javax.wsdl.xml.WSDLReader reader = factory.newWSDLReader();
            reader.setFeature("javax.wsdl.verbose", false);
            reader.setFeature("javax.wsdl.importDocuments", true);
            def = reader.readWSDL(wsdlFile.toAbsolutePath().toString());
        } catch (WSDLException e) {
            throw new RuntimeException("Failed to read WSDL: " + wsdlFile, e);
        }

        // Guard: skip WSDL 2.0 files
        if (def.getNamespace("") != null && def.getNamespace("").contains(WSDL2_NS)) {
            ctx.warn("Skipping WSDL 2.0 file (not supported): " + wsdlFile.getFileName());
            return null;
        }

        // Parse inline <types> into the shared schema registry
        parseInlineSchemas(def, wsdlFile);

        // Build one ServiceDefinition per WSDL service
        return buildServiceDefinition(def, wsdlFile);
    }

    // ── Inline schema extraction ──────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private void parseInlineSchemas(Definition def, Path wsdlFile) {
        Types types = def.getTypes();
        if (types == null) return;

        // Collect any XSD schema elements embedded in <wsdl:types>
        List<Path> inlineSchemaFiles = new ArrayList<>();
        for (ExtensibilityElement ext : (List<ExtensibilityElement>) types.getExtensibilityElements()) {
            QName elementType = ext.getElementType();
            if (elementType != null && "schema".equals(elementType.getLocalPart())) {
                // The schema is embedded — write it out to a temp file so XsdParser can handle it,
                // or parse using the DOM source directly.
                // For now, log and skip; full inline schema handling is a future enhancement.
                log.debug("Inline XSD schema found in WSDL {} — delegating to XsdParser not yet supported inline",
                        wsdlFile.getFileName());
            }
        }
    }

    // ── Service + port extraction ─────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private ServiceDefinition buildServiceDefinition(Definition def, Path wsdlFile) {
        // Prefer the first declared service; fall back to the filename
        String serviceName = wsdlFile.getFileName().toString().replaceFirst("\\.wsdl$", "");
        String serverUrl   = null;

        Map<QName, Service> services = def.getServices();
        Service wsdlService = services.isEmpty() ? null : services.values().iterator().next();

        if (wsdlService != null) {
            serviceName = wsdlService.getQName().getLocalPart();
            serverUrl   = extractServerUrl(wsdlService);
        }

        ServiceDefinition svc = ServiceDefinition.builder()
                .name(serviceName).version("1.0.0")
                .build();

        if (serverUrl != null) svc.addServerUrl(serverUrl);

        // Build HTTP method map from bindings: operationName → HTTP verb
        Map<String, String> httpMethods = parseBindings(def);

        // Build operations from portTypes
        for (OperationDefinition op : parsePortTypes(def, httpMethods)) {
            svc.addOperation(op);
        }

        return svc;
    }

    @SuppressWarnings("unchecked")
    private String extractServerUrl(Service wsdlService) {
        for (Port port : (Collection<Port>) wsdlService.getPorts().values()) {
            for (ExtensibilityElement ext : (List<ExtensibilityElement>) port.getExtensibilityElements()) {
                if (ext instanceof HTTPAddress httpAddr)   return httpAddr.getLocationURI();
                if (ext instanceof SOAPAddress soapAddr)  return soapAddr.getLocationURI();
                if (ext instanceof SOAP12Address soap12)  return soap12.getLocationURI();
            }
        }
        return null;
    }

    // ── Binding analysis ──────────────────────────────────────────────────────

    /**
     * Returns a map of WSDL operation name → HTTP verb.
     * Operations backed by SOAP bindings are marked with "POST" and flagged via content-type.
     */
    @SuppressWarnings("unchecked")
    private Map<String, String> parseBindings(Definition def) {
        Map<String, String> httpMethods  = new LinkedHashMap<>();
        Map<String, Boolean> soapOps     = new LinkedHashMap<>();

        for (Binding binding : (Collection<Binding>) def.getAllBindings().values()) {
            boolean isSoap = isSoapBinding(binding);

            for (BindingOperation bop : (List<BindingOperation>) binding.getBindingOperations()) {
                String opName = bop.getName();
                if (isSoap) {
                    httpMethods.put(opName, "POST");
                    soapOps.put(opName, true);
                } else {
                    // Look for HTTP verb in HTTPOperation extension
                    for (ExtensibilityElement ext :
                            (List<ExtensibilityElement>) bop.getExtensibilityElements()) {
                        if (ext instanceof HTTPOperation httpOp) {
                            String verb = httpOp.getLocationURI();
                            // wsdl4j stores the verb in locationURI for HTTP bindings
                            if (verb != null && !verb.isBlank()) {
                                httpMethods.put(opName, verb.toUpperCase());
                            }
                        }
                    }
                    httpMethods.putIfAbsent(opName, "POST");
                }
            }
        }

        // Store SOAP flag in a thread-local-style context via warnings isn't ideal;
        // we pass it back through the httpMethods map using a sentinel prefix instead.
        soapOps.forEach((op, isSoap) -> {
            if (isSoap) httpMethods.put(op + "\0soap", "true");
        });

        return httpMethods;
    }

    @SuppressWarnings("unchecked")
    private boolean isSoapBinding(Binding binding) {
        for (ExtensibilityElement ext :
                (List<ExtensibilityElement>) binding.getExtensibilityElements()) {
            if (ext instanceof SOAPBinding || ext instanceof SOAP12Binding) return true;
        }
        return false;
    }

    // ── PortType / operation extraction ──────────────────────────────────────

    @SuppressWarnings("unchecked")
    private List<OperationDefinition> parsePortTypes(Definition def,
                                                      Map<String, String> httpMethods) {
        List<OperationDefinition> ops = new ArrayList<>();

        for (PortType portType : (Collection<PortType>) def.getAllPortTypes().values()) {
            String tag = portType.getQName().getLocalPart();

            for (Operation wsdlOp : (List<Operation>) portType.getOperations()) {
                ops.add(buildOperation(wsdlOp, tag, httpMethods));
            }
        }
        return ops;
    }

    @SuppressWarnings("unchecked")
    private OperationDefinition buildOperation(Operation wsdlOp,
                                                String tag,
                                                Map<String, String> httpMethods) {
        String name   = wsdlOp.getName();
        String method = httpMethods.getOrDefault(name, "POST");
        boolean isSoap = "true".equals(httpMethods.get(name + "\0soap"));

        OperationDefinition op = OperationDefinition.builder()
                .path("/" + toKebabCase(name))
                .httpMethod(method)
                .operationId(name)
                .summary(name)
                .wsdlOperationName(name)
                .build();
        op.addTag(tag);

        if (isSoap) {
            op.setRequestContentType("text/xml");
            op.setResponseContentType("text/xml");
        }

        // Input message → requestBody
        if (wsdlOp.getInput() != null) {
            SchemaDefinition requestSchema = messageToSchema(wsdlOp.getInput().getMessage());
            if (requestSchema != null) op.setRequestBody(requestSchema);
        }

        // Output message → 200 response
        if (wsdlOp.getOutput() != null) {
            SchemaDefinition responseSchema = messageToSchema(wsdlOp.getOutput().getMessage());
            if (responseSchema != null) op.addResponse(200, responseSchema);
        }

        // Fault messages → 4xx/5xx responses (mapped to 400 for simplicity)
        for (Fault fault : (Collection<Fault>) wsdlOp.getFaults().values()) {
            SchemaDefinition faultSchema = messageToSchema(fault.getMessage());
            if (faultSchema != null) op.addResponse(400, faultSchema);
        }

        return op;
    }

    // ── Message / part resolution ─────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private SchemaDefinition messageToSchema(Message message) {
        if (message == null) return null;

        Map<String, Part> parts = message.getParts();
        if (parts == null || parts.isEmpty()) return null;

        if (parts.size() == 1) {
            return partToSchema(parts.values().iterator().next());
        }

        // Multiple parts: wrap in an OBJECT schema with one property per part
        SchemaDefinition wrapper = SchemaDefinition.builder()
                .name(message.getQName().getLocalPart()).type(SchemaType.OBJECT)
                .build();
        for (Part part : parts.values()) {
            SchemaDefinition prop = partToSchema(part);
            if (prop != null) {
                prop.setName(part.getName());
                wrapper.addProperty(prop);
            }
        }
        return wrapper;
    }

    private SchemaDefinition partToSchema(Part part) {
        // Part with element reference
        if (part.getElementName() != null) {
            String localName = part.getElementName().getLocalPart();
            String ns        = part.getElementName().getNamespaceURI();
            SchemaDefinition resolved = ctx.resolveSchema(ns, localName);
            if (resolved != null) return resolved;
            // Not yet in registry — emit a $ref to be resolved later
            return SchemaDefinition.builder()
                    .name(part.getName()).type(SchemaType.REF)
                    .ref("#/components/schemas/" + localName)
                    .build();
        }

        // Part with type reference
        if (part.getTypeName() != null) {
            String localName = part.getTypeName().getLocalPart();
            String ns        = part.getTypeName().getNamespaceURI();
            SchemaDefinition resolved = ctx.resolveSchema(ns, localName);
            if (resolved != null) return resolved;
            return SchemaDefinition.builder()
                    .name(part.getName()).type(SchemaType.REF)
                    .ref("#/components/schemas/" + localName)
                    .build();
        }

        return SchemaDefinition.builder().name(part.getName()).type(SchemaType.OBJECT).build();
    }

    // ── Utilities ─────────────────────────────────────────────────────────────

    /** Converts a camelCase or PascalCase name to kebab-case for use as an OAS path segment. */
    private static String toKebabCase(String name) {
        return name.replaceAll("([A-Z])", "-$1").toLowerCase().replaceFirst("^-", "");
    }
}
