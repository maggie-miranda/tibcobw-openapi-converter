package com.example.tibco.converter.scanner;

import lombok.Getter;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable result of a {@link ProjectFileScanner#scan()} call.
 */
@Getter
public class ScanResult {

    private final List<Path> wsdlFiles;
    private final List<Path> xsdFiles;
    private final List<Path> processFiles;
    private final List<Path> connectorFiles;

    public ScanResult(List<Path> wsdlFiles,
                      List<Path> xsdFiles,
                      List<Path> processFiles,
                      List<Path> connectorFiles) {
        this.wsdlFiles      = Collections.unmodifiableList(wsdlFiles);
        this.xsdFiles       = Collections.unmodifiableList(xsdFiles);
        this.processFiles   = Collections.unmodifiableList(processFiles);
        this.connectorFiles = Collections.unmodifiableList(connectorFiles);
    }

    public boolean isEmpty() {
        return wsdlFiles.isEmpty() && xsdFiles.isEmpty()
                && processFiles.isEmpty() && connectorFiles.isEmpty();
    }

    /**
     * Returns a map of basename (e.g. "service.wsdl") → Path for the given file list.
     * Useful for building lookup indexes in ParseContext.
     */
    public static Map<String, Path> indexByBasename(List<Path> files) {
        Map<String, Path> index = new LinkedHashMap<>();
        for (Path p : files) {
            index.put(p.getFileName().toString(), p);
        }
        return index;
    }
}
