package com.example.tibco.converter;

import java.nio.file.Path;
import java.util.List;

/**
 * Result of a {@link ConverterFacade#convert} call.
 */
public record ConversionResult(
        List<Path> generatedFiles,
        List<String> warnings,
        boolean success
) {

    public static ConversionResult failure(List<String> warnings) {
        return new ConversionResult(List.of(), warnings, false);
    }
}
