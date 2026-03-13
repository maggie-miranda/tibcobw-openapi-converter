package com.example.tibco.converter;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

class ConverterFacadeIntegrationTest {

    @TempDir
    Path outputDir;

    @Test
    void convertsFullProjectToYaml() throws IOException {
        Path projectRoot = projectRoot();
        ConversionOptions opts = ConversionOptions.defaults(outputDir);

        ConversionResult result = new ConverterFacade().convert(projectRoot, opts);

        assertThat(result.success()).isTrue();
        assertThat(result.generatedFiles()).isNotEmpty();
        result.generatedFiles().forEach(f ->
                assertThat(f.toString()).endsWith(".yaml"));
    }

    @Test
    void generatedYamlContainsOpenApiHeader() throws IOException {
        Path projectRoot = projectRoot();
        ConversionResult result = new ConverterFacade().convert(projectRoot, ConversionOptions.defaults(outputDir));

        assertThat(result.generatedFiles()).isNotEmpty();
        for (Path file : result.generatedFiles()) {
            String content = Files.readString(file);
            assertThat(content)
                    .as("File %s should contain openapi version", file.getFileName())
                    .contains("openapi");
        }
    }

    @Test
    void emptyDirectoryReturnsFailure() throws IOException {
        Path emptyDir = outputDir.resolve("empty");
        Files.createDirectories(emptyDir);

        ConversionResult result = new ConverterFacade().convert(emptyDir, ConversionOptions.defaults(outputDir));

        assertThat(result.success()).isFalse();
        assertThat(result.generatedFiles()).isEmpty();
    }

    @Test
    void jsonOutputProducedWhenRequested() throws IOException {
        ConversionOptions opts = new ConversionOptions(
                ConversionOptions.OutputFormat.JSON, outputDir, false, true);

        ConversionResult result = new ConverterFacade().convert(projectRoot(), opts);

        assertThat(result.success()).isTrue();
        result.generatedFiles().forEach(f ->
                assertThat(f.toString()).endsWith(".json"));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static Path projectRoot() {
        try {
            return Paths.get(Objects.requireNonNull(
                    ConverterFacadeIntegrationTest.class.getClassLoader()
                            .getResource("samples/tibco-bw-project")).toURI());
        } catch (URISyntaxException e) {
            throw new RuntimeException(e);
        }
    }
}
