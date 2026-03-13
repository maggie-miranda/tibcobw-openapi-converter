package com.example.tibco.converter;

import com.example.tibco.converter.generator.OasDocumentGenerator;
import com.example.tibco.converter.generator.OasSerializer;
import com.example.tibco.converter.generator.OasValidator;
import com.example.tibco.converter.model.ParseContext;
import com.example.tibco.converter.model.ServiceDefinition;
import com.example.tibco.converter.scanner.ProjectFileScanner;
import com.example.tibco.converter.scanner.ScanResult;
import io.swagger.v3.oas.models.OpenAPI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Orchestrates the full conversion pipeline:
 * Scanner → Parsers → Mappers → Generator → serialized OAS files.
 */
public class ConverterFacade {

    private static final Logger log = LoggerFactory.getLogger(ConverterFacade.class);

    public ConversionResult convert(Path projectRoot, ConversionOptions options) throws IOException {
        log.info("Starting conversion: input={} output={} format={}",
                projectRoot, options.outputDirectory(), options.format());

        // ── 1. Scan ───────────────────────────────────────────────────────────
        ScanResult scan = new ProjectFileScanner(projectRoot).scan();
        if (scan.isEmpty()) {
            log.warn("No convertible files found in {}", projectRoot);
            return ConversionResult.failure(List.of("No convertible files found in " + projectRoot));
        }

        // ── 2. Build shared parse context ─────────────────────────────────────
        ParseContext ctx = buildParseContext(scan);

        // ── 3. Parse (XSD → WSDL → BW process) ───────────────────────────────
        // Parsers are invoked in dependency order inside each phase.
        // Phase 3–5 implementations will fill this in.
        List<com.example.tibco.converter.model.ServiceDefinition> services = parse(scan, ctx);

        if (services.isEmpty()) {
            List<String> warnings = new ArrayList<>(ctx.getWarnings());
            warnings.add("No services discovered after parsing.");
            return ConversionResult.failure(warnings);
        }

        // ── 4. Generate & serialize ───────────────────────────────────────────
        Files.createDirectories(options.outputDirectory());
        List<Path> generatedFiles = generate(services, ctx, options);

        List<String> warnings = new ArrayList<>(ctx.getWarnings());
        boolean success = !ctx.hasWarnings() || !options.failOnWarning();

        log.info("Conversion complete — {} file(s) written, {} warning(s)", generatedFiles.size(), warnings.size());
        return new ConversionResult(generatedFiles, warnings, success);
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private ParseContext buildParseContext(ScanResult scan) {
        ParseContext ctx = new ParseContext();

        // Index WSDL files by basename (without extension) for cross-reference resolution
        ScanResult.indexByBasename(scan.getWsdlFiles())
                  .forEach((name, path) -> ctx.indexWsdl(stripExtension(name), path));

        // Index XSD files by basename; namespace URI is filled in by XsdParser after parsing
        ScanResult.indexByBasename(scan.getXsdFiles())
                  .forEach((name, path) -> ctx.indexXsd(stripExtension(name), path));

        return ctx;
    }

    private List<com.example.tibco.converter.model.ServiceDefinition> parse(ScanResult scan, ParseContext ctx) {
        List<com.example.tibco.converter.model.ServiceDefinition> services = new ArrayList<>();

        // Phase 3: XSD
        if (!scan.getXsdFiles().isEmpty()) {
            com.example.tibco.converter.parser.XsdParser xsdParser =
                    new com.example.tibco.converter.parser.XsdParser(ctx);
            xsdParser.parse(scan.getXsdFiles());
            // schemas are registered directly into ctx by the parser
        }

        // Phase 4: WSDL
        if (!scan.getWsdlFiles().isEmpty()) {
            com.example.tibco.converter.parser.WsdlParser wsdlParser =
                    new com.example.tibco.converter.parser.WsdlParser(ctx);
            for (Path wsdlFile : scan.getWsdlFiles()) {
                try {
                    services.add(wsdlParser.parse(wsdlFile));
                } catch (Exception e) {
                    ctx.warn("Failed to parse WSDL " + wsdlFile.getFileName() + ": " + e.getMessage());
                    log.error("Failed to parse WSDL {}", wsdlFile, e);
                }
            }
        }

        // Phase 5: BW process files
        if (!scan.getProcessFiles().isEmpty()) {
            com.example.tibco.converter.parser.BwProcessParser bwParser =
                    new com.example.tibco.converter.parser.BwProcessParser(ctx);
            for (Path processFile : scan.getProcessFiles()) {
                try {
                    com.example.tibco.converter.model.ServiceDefinition svc = bwParser.parse(processFile);
                    if (svc != null) services.add(svc);
                } catch (Exception e) {
                    ctx.warn("Failed to parse process " + processFile.getFileName() + ": " + e.getMessage());
                    log.error("Failed to parse process {}", processFile, e);
                }
            }
        }

        return services;
    }

    private List<Path> generate(
            List<ServiceDefinition> services,
            ParseContext ctx,
            ConversionOptions options) throws IOException {

        OasDocumentGenerator generator = new OasDocumentGenerator();
        OasSerializer serializer       = new OasSerializer();
        OasValidator validator         = new OasValidator();
        List<Path> generated           = new ArrayList<>();

        for (ServiceDefinition svc : services) {
            OpenAPI api = generator.generate(svc, ctx);

            List<String> validationMessages = validator.validate(api);
            validationMessages.forEach(ctx::warn);

            String baseName = sanitizeFilename(svc.getName());

            if (options.format() != ConversionOptions.OutputFormat.JSON) {
                Path yamlFile = options.outputDirectory().resolve(baseName + ".yaml");
                serializer.serializeYaml(api, yamlFile);
                generated.add(yamlFile);
                log.info("Written: {}", yamlFile);
            }
            if (options.format() != ConversionOptions.OutputFormat.YAML) {
                Path jsonFile = options.outputDirectory().resolve(baseName + ".json");
                serializer.serializeJson(api, jsonFile);
                generated.add(jsonFile);
                log.info("Written: {}", jsonFile);
            }
        }

        return generated;
    }

    private static String stripExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    private static String sanitizeFilename(String name) {
        return name.replaceAll("[^a-zA-Z0-9_\\-]", "_");
    }
}
