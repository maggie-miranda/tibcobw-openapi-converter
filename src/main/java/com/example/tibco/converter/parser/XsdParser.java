package com.example.tibco.converter.parser;

import com.example.tibco.converter.model.ParseContext;
import com.example.tibco.converter.model.SchemaDefinition;
import com.example.tibco.converter.model.SchemaDefinition.SchemaType;
import org.apache.ws.commons.schema.*;
import org.apache.ws.commons.schema.XmlSchemaUse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.xml.namespace.QName;
import javax.xml.transform.stream.StreamSource;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Parses XSD files into {@link SchemaDefinition}s and registers them in the shared
 * {@link ParseContext} for cross-file reference resolution by later parsers.
 */
public class XsdParser {

    private static final Logger log = LoggerFactory.getLogger(XsdParser.class);

    private static final String W3C_SCHEMA_NS = "http://www.w3.org/2001/XMLSchema";

    /** Maps XSD built-in QNames to (OAS type, OAS format) pairs. */
    private static final Map<String, String[]> XSD_TYPE_MAP = Map.ofEntries(
            Map.entry("string",          new String[]{"string",  null}),
            Map.entry("normalizedString",new String[]{"string",  null}),
            Map.entry("token",           new String[]{"string",  null}),
            Map.entry("boolean",         new String[]{"boolean", null}),
            Map.entry("int",             new String[]{"integer", "int32"}),
            Map.entry("integer",         new String[]{"integer", null}),
            Map.entry("long",            new String[]{"integer", "int64"}),
            Map.entry("short",           new String[]{"integer", "int32"}),
            Map.entry("byte",            new String[]{"integer", "int32"}),
            Map.entry("unsignedInt",     new String[]{"integer", "int64"}),
            Map.entry("unsignedLong",    new String[]{"integer", null}),
            Map.entry("unsignedShort",   new String[]{"integer", "int32"}),
            Map.entry("decimal",         new String[]{"number",  null}),
            Map.entry("float",           new String[]{"number",  "float"}),
            Map.entry("double",          new String[]{"number",  "double"}),
            Map.entry("dateTime",        new String[]{"string",  "date-time"}),
            Map.entry("date",            new String[]{"string",  "date"}),
            Map.entry("time",            new String[]{"string",  "time"}),
            Map.entry("base64Binary",    new String[]{"string",  "byte"}),
            Map.entry("hexBinary",       new String[]{"string",  "binary"}),
            Map.entry("anyURI",          new String[]{"string",  "uri"}),
            Map.entry("QName",           new String[]{"string",  null}),
            Map.entry("ID",              new String[]{"string",  null}),
            Map.entry("IDREF",           new String[]{"string",  null}),
            Map.entry("any",             new String[]{"object",  null})
    );

    private final ParseContext ctx;

    public XsdParser(ParseContext ctx) {
        this.ctx = ctx;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Parses all given XSD files, registers resulting schemas in the shared context,
     * and returns the full list of discovered schemas.
     */
    public List<SchemaDefinition> parse(List<Path> xsdFiles) {
        XmlSchemaCollection collection = new XmlSchemaCollection();

        for (Path xsdFile : xsdFiles) {
            try {
                collection.read(new StreamSource(xsdFile.toFile()));
                log.debug("Loaded XSD: {}", xsdFile.getFileName());
            } catch (Exception e) {
                ctx.warn("Could not load XSD " + xsdFile.getFileName() + ": " + e.getMessage());
                log.error("Failed to load XSD {}", xsdFile, e);
            }
        }

        List<SchemaDefinition> all = new ArrayList<>();
        for (XmlSchema schema : collection.getXmlSchemas()) {
            if (W3C_SCHEMA_NS.equals(schema.getTargetNamespace())) continue;
            all.addAll(processSchema(schema));
        }

        log.info("XSD parsing complete — {} schema(s) registered", all.size());
        return all;
    }

    // ── Schema processing ─────────────────────────────────────────────────────

    private List<SchemaDefinition> processSchema(XmlSchema schema) {
        List<SchemaDefinition> results = new ArrayList<>();
        String ns = schema.getTargetNamespace();

        for (XmlSchemaObject item : schema.getItems()) {
            SchemaDefinition sd = null;

            if (item instanceof XmlSchemaComplexType ct && ct.getName() != null) {
                sd = processComplexType(ct, ns);
            } else if (item instanceof XmlSchemaSimpleType st && st.getName() != null) {
                sd = processSimpleType(st, ns);
            } else if (item instanceof XmlSchemaElement el && el.getName() != null) {
                sd = processTopLevelElement(el, ns);
            }

            if (sd != null) {
                ctx.registerSchema(sd);
                results.add(sd);
            }
        }
        return results;
    }

    // ── Complex types ─────────────────────────────────────────────────────────

    private SchemaDefinition processComplexType(XmlSchemaComplexType ct, String namespace) {
        SchemaDefinition sd = SchemaDefinition.builder()
                .name(ct.getName()).type(SchemaType.OBJECT)
                .namespace(namespace).sourceTypeName(ct.getName())
                .build();

        XmlSchemaContentModel contentModel = ct.getContentModel();
        if (contentModel instanceof XmlSchemaComplexContent cc) {
            if (cc.getContent() instanceof XmlSchemaComplexContentExtension ext) {
                // Inheritance: base type becomes a $ref; extended fields are added as properties
                QName baseTypeName = ext.getBaseTypeName();
                SchemaDefinition baseRef = SchemaDefinition.builder()
                        .type(SchemaType.REF).ref(resolveRef(baseTypeName))
                        .build();
                sd.addProperty(baseRef);
                addParticleProperties(sd, ext.getParticle());
                addAttributeProperties(sd, ext.getAttributes());
            } else if (cc.getContent() instanceof XmlSchemaComplexContentRestriction res) {
                addParticleProperties(sd, res.getParticle());
            }
        } else {
            addParticleProperties(sd, ct.getParticle());
            addAttributeProperties(sd, ct.getAttributes());
        }

        return sd;
    }

    private void addParticleProperties(SchemaDefinition parent, XmlSchemaParticle particle) {
        if (particle == null) return;

        if (particle instanceof XmlSchemaSequence seq) {
            for (XmlSchemaSequenceMember member : seq.getItems()) {
                if (member instanceof XmlSchemaElement el) {
                    parent.addProperty(elementToProperty(el));
                }
            }
        } else if (particle instanceof XmlSchemaAll all) {
            for (XmlSchemaAllMember member : all.getItems()) {
                if (member instanceof XmlSchemaElement el) {
                    parent.addProperty(elementToProperty(el));
                }
            }
        } else if (particle instanceof XmlSchemaChoice choice) {
            // OAS doesn't have a direct choice equivalent; flatten all options as optional properties
            for (XmlSchemaChoiceMember member : choice.getItems()) {
                if (member instanceof XmlSchemaElement el) {
                    SchemaDefinition prop = elementToProperty(el);
                    prop.setRequired(false);
                    parent.addProperty(prop);
                }
            }
        }
    }

    private void addAttributeProperties(SchemaDefinition parent, List<XmlSchemaAttributeOrGroupRef> attrs) {
        if (attrs == null) return;
        for (XmlSchemaAttributeOrGroupRef attr : attrs) {
            if (attr instanceof XmlSchemaAttribute a && a.getName() != null) {
                boolean req = a.getUse() == XmlSchemaUse.REQUIRED;
                SchemaDefinition prop = resolveSchemaForType(a.getSchemaTypeName());
                prop.setName(a.getName());
                prop.setRequired(req);
                parent.addProperty(prop);
            }
        }
    }

    private SchemaDefinition elementToProperty(XmlSchemaElement el) {
        boolean required = el.getMinOccurs() > 0;
        boolean isArray  = el.getMaxOccurs() > 1 || el.getMaxOccurs() == Long.MAX_VALUE;

        SchemaDefinition prop;

        if (el.getSchemaType() instanceof XmlSchemaComplexType inlineCt) {
            // Anonymous inline complex type
            prop = processComplexType(inlineCt, null);
            prop.setName(el.getName());
        } else if (el.getSchemaType() instanceof XmlSchemaSimpleType inlineSt) {
            prop = processSimpleType(inlineSt, null);
            prop.setName(el.getName());
        } else if (el.getSchemaTypeName() != null) {
            prop = resolveSchemaForType(el.getSchemaTypeName());
            prop.setName(el.getName());
        } else {
            prop = SchemaDefinition.builder().name(el.getName()).type(SchemaType.OBJECT).build();
        }

        if (isArray) {
            prop = SchemaDefinition.builder().name(el.getName()).type(SchemaType.ARRAY).items(prop).build();
        }

        prop.setRequired(required);
        return prop;
    }

    // ── Simple types ──────────────────────────────────────────────────────────

    private SchemaDefinition processSimpleType(XmlSchemaSimpleType st, String namespace) {
        String typeName = st.getName() != null ? st.getName() : "";
        SchemaDefinition sd;

        XmlSchemaSimpleTypeContent content = st.getContent();
        if (content instanceof XmlSchemaSimpleTypeRestriction restriction) {
            // Check for enumeration facets
            List<String> enumValues = new ArrayList<>();
            for (XmlSchemaFacet facet : restriction.getFacets()) {
                if (facet instanceof XmlSchemaEnumerationFacet ef) {
                    if (ef.getValue() != null) enumValues.add(ef.getValue().toString());
                }
            }

            if (!enumValues.isEmpty()) {
                sd = SchemaDefinition.builder().name(typeName).type(SchemaType.ENUM).build();
                enumValues.forEach(sd::addEnumValue);
            } else {
                // Restriction on a base type (e.g. pattern, length) — map to base type
                sd = resolveSchemaForType(restriction.getBaseTypeName());
                sd.setName(typeName);
            }
        } else if (content instanceof XmlSchemaSimpleTypeList list) {
            SchemaDefinition itemSchema = list.getItemType() != null
                    ? processSimpleType(list.getItemType(), namespace)
                    : resolveSchemaForType(list.getItemTypeName());
            sd = SchemaDefinition.builder().name(typeName).type(SchemaType.ARRAY).items(itemSchema).build();
        } else {
            sd = SchemaDefinition.builder().name(typeName).type(SchemaType.STRING).build();
        }

        sd.setNamespace(namespace);
        sd.setSourceTypeName(typeName);
        return sd;
    }

    // ── Top-level elements ────────────────────────────────────────────────────

    private SchemaDefinition processTopLevelElement(XmlSchemaElement el, String namespace) {
        SchemaDefinition sd;

        if (el.getSchemaType() instanceof XmlSchemaComplexType ct) {
            sd = processComplexType(ct, namespace);
            sd.setName(el.getName());
        } else if (el.getSchemaType() instanceof XmlSchemaSimpleType st) {
            sd = processSimpleType(st, namespace);
            sd.setName(el.getName());
        } else if (el.getSchemaTypeName() != null) {
            // Element that references an existing type — wrap as a REF
            sd = SchemaDefinition.builder()
                    .name(el.getName()).type(SchemaType.REF)
                    .ref(resolveRef(el.getSchemaTypeName()))
                    .build();
        } else {
            sd = SchemaDefinition.builder().name(el.getName()).type(SchemaType.OBJECT).build();
        }

        sd.setNamespace(namespace);
        sd.setSourceTypeName(el.getName());
        return sd;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Resolves an XSD QName to a {@link SchemaDefinition}.
     * Built-in XSD types are mapped directly; all others become REFs.
     */
    private SchemaDefinition resolveSchemaForType(QName typeName) {
        if (typeName == null) return SchemaDefinition.builder().type(SchemaType.OBJECT).build();

        if (W3C_SCHEMA_NS.equals(typeName.getNamespaceURI())) {
            String[] mapping = XSD_TYPE_MAP.get(typeName.getLocalPart());
            if (mapping != null) {
                SchemaType schemaType = switch (mapping[0]) {
                    case "integer" -> SchemaType.INTEGER;
                    case "number"  -> SchemaType.NUMBER;
                    case "boolean" -> SchemaType.BOOLEAN;
                    default        -> SchemaType.STRING;
                };
                SchemaDefinition sd = SchemaDefinition.builder().type(schemaType).build();
                if (mapping[1] != null) sd.setFormat(mapping[1]);
                return sd;
            }
            // Unknown built-in — fall through to string
            return SchemaDefinition.builder().type(SchemaType.STRING).build();
        }

        // Non-built-in type — emit a $ref
        return SchemaDefinition.builder().type(SchemaType.REF).ref(resolveRef(typeName)).build();
    }

    /**
     * Converts an XSD QName to an OAS $ref string: {@code #/components/schemas/LocalName}.
     * Logs a warning if the target namespace is unknown.
     */
    private String resolveRef(QName qname) {
        if (qname == null) return "#/components/schemas/object";
        String ns = qname.getNamespaceURI();
        String local = qname.getLocalPart();
        if (ns != null && !ns.isBlank() && !W3C_SCHEMA_NS.equals(ns)
                && ctx.resolveXsd(ns) == null) {
            ctx.warn("Unresolved namespace in $ref: {" + ns + "}" + local);
        }
        return "#/components/schemas/" + local;
    }
}
