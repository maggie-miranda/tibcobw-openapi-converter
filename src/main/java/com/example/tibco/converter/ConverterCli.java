package com.example.tibco.converter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Command-line entry point for the TIBCO BW → OpenAPI converter.
 *
 * <pre>
 * Usage: converter --input &lt;dir&gt; --output &lt;dir&gt; [--format yaml|json|both] [--fail-on-warning]
 * </pre>
 *
 * Exit codes:
 * <ul>
 *   <li>0 — success</li>
 *   <li>1 — conversion error</li>
 *   <li>2 — warnings present and {@code --fail-on-warning} was set</li>
 * </ul>
 */
public class ConverterCli {

    private static final Logger log = LoggerFactory.getLogger(ConverterCli.class);

    public static void main(String[] args) {
        System.exit(new ConverterCli().run(args));
    }

    int run(String[] args) {
        Args parsed;
        try {
            parsed = parseArgs(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            printUsage();
            return 1;
        }

        ConversionOptions options = new ConversionOptions(
                parsed.format,
                parsed.outputDir,
                parsed.failOnWarning,
                true
        );

        ConversionResult result;
        try {
            result = new ConverterFacade().convert(parsed.inputDir, options);
        } catch (IOException e) {
            System.err.println("Conversion failed: " + e.getMessage());
            log.error("Conversion failed", e);
            return 1;
        }

        result.warnings().forEach(w -> System.out.println("WARN: " + w));

        if (!result.success()) {
            System.err.println("Conversion completed with errors.");
            return 1;
        }

        result.generatedFiles().forEach(f -> System.out.println("Generated: " + f));
        System.out.printf("Done — %d file(s) written%n", result.generatedFiles().size());

        return (!result.warnings().isEmpty() && parsed.failOnWarning) ? 2 : 0;
    }

    // ── Argument parsing ──────────────────────────────────────────────────────

    private static Args parseArgs(String[] raw) {
        Path inputDir      = null;
        Path outputDir     = null;
        ConversionOptions.OutputFormat format = ConversionOptions.OutputFormat.YAML;
        boolean failOnWarning = false;

        List<String> args = new ArrayList<>(List.of(raw));

        for (int i = 0; i < args.size(); i++) {
            switch (args.get(i)) {
                case "--input"  -> inputDir   = Paths.get(requireNext(args, i++, "--input"));
                case "--output" -> outputDir  = Paths.get(requireNext(args, i++, "--output"));
                case "--format" -> format     = parseFormat(requireNext(args, i++, "--format"));
                case "--fail-on-warning" -> failOnWarning = true;
                default -> throw new IllegalArgumentException("Unknown argument: " + args.get(i));
            }
        }

        if (inputDir == null)  throw new IllegalArgumentException("--input is required");
        if (outputDir == null) throw new IllegalArgumentException("--output is required");

        return new Args(inputDir, outputDir, format, failOnWarning);
    }

    private static String requireNext(List<String> args, int i, String flag) {
        if (i + 1 >= args.size()) throw new IllegalArgumentException(flag + " requires a value");
        return args.get(i + 1);
    }

    private static ConversionOptions.OutputFormat parseFormat(String value) {
        return switch (value.toLowerCase()) {
            case "yaml" -> ConversionOptions.OutputFormat.YAML;
            case "json" -> ConversionOptions.OutputFormat.JSON;
            case "both" -> ConversionOptions.OutputFormat.BOTH;
            default     -> throw new IllegalArgumentException("Invalid format: " + value + " (expected yaml, json, or both)");
        };
    }

    private static void printUsage() {
        System.err.println("""
                Usage: converter --input <dir> --output <dir> [OPTIONS]

                Options:
                  --input  <dir>          TIBCO BW project root directory (required)
                  --output <dir>          Output directory for generated OAS files (required)
                  --format yaml|json|both Output format (default: yaml)
                  --fail-on-warning       Exit with code 2 if any warnings are produced

                Exit codes:
                  0  Success
                  1  Error
                  2  Warnings present (only when --fail-on-warning is set)
                """);
    }

    private record Args(
            Path inputDir,
            Path outputDir,
            ConversionOptions.OutputFormat format,
            boolean failOnWarning
    ) {}
}
