package com.example.tibco.converter;

import java.nio.file.Path;

/**
 * Options controlling a single conversion run.
 */
public record ConversionOptions(
        OutputFormat format,
        Path outputDirectory,
        boolean failOnWarning,
        boolean generateOneFilePerService
) {

    public enum OutputFormat { YAML, JSON, BOTH }

    /** Convenience factory: YAML output, one file per service, no fail-on-warning. */
    public static ConversionOptions defaults(Path outputDirectory) {
        return new ConversionOptions(OutputFormat.YAML, outputDirectory, false, true);
    }
}
