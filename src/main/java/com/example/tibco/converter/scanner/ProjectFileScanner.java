package com.example.tibco.converter.scanner;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Walks a Tibco BW project directory and categorises XML source files
 * by type: WSDL, XSD, BW process, and HTTP connector XMLs.
 */
public class ProjectFileScanner {

    private static final Logger log = LoggerFactory.getLogger(ProjectFileScanner.class);

    private static final Set<String> CONNECTOR_ROOT_ELEMENTS =
            Set.of("HTTPConnector", "RESTService", "HTTPClient");

    private static final XMLInputFactory XML_FACTORY = XMLInputFactory.newInstance();

    private final Path projectRoot;

    public ProjectFileScanner(Path projectRoot) {
        if (!Files.isDirectory(projectRoot)) {
            throw new IllegalArgumentException("Project root does not exist or is not a directory: " + projectRoot);
        }
        this.projectRoot = projectRoot;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    public ScanResult scan() throws IOException {
        log.info("Scanning project root: {}", projectRoot);

        List<Path> wsdlFiles       = new ArrayList<>();
        List<Path> xsdFiles        = new ArrayList<>();
        List<Path> processFiles    = new ArrayList<>();
        List<Path> connectorFiles  = new ArrayList<>();

        try (Stream<Path> walk = Files.walk(projectRoot)) {
            walk.filter(Files::isRegularFile)
                .forEach(file -> categorise(file, wsdlFiles, xsdFiles, processFiles, connectorFiles));
        }

        log.info("Scan complete — WSDL: {}, XSD: {}, .process: {}, connectors: {}",
                wsdlFiles.size(), xsdFiles.size(), processFiles.size(), connectorFiles.size());

        return new ScanResult(wsdlFiles, xsdFiles, processFiles, connectorFiles);
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private void categorise(Path file,
                            List<Path> wsdl,
                            List<Path> xsd,
                            List<Path> process,
                            List<Path> connectors) {
        String name = file.getFileName().toString().toLowerCase();

        if (name.endsWith(".wsdl")) {
            wsdl.add(file);
        } else if (name.endsWith(".xsd")) {
            xsd.add(file);
        } else if (name.endsWith(".process")) {
            process.add(file);
        } else if (name.endsWith(".xml") && isConnectorXml(file)) {
            connectors.add(file);
        }
    }

    /**
     * Peeks at the root element to decide if this is an HTTP connector descriptor.
     * Recognised root elements: HTTPConnector, RESTService, HTTPClient.
     * Uses StAX and reads only until the first START_ELEMENT to keep it fast.
     */
    private boolean isConnectorXml(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            XMLStreamReader reader = XML_FACTORY.createXMLStreamReader(in);
            try {
                while (reader.hasNext()) {
                    if (reader.next() == XMLStreamConstants.START_ELEMENT) {
                        return CONNECTOR_ROOT_ELEMENTS.contains(reader.getLocalName());
                    }
                }
            } finally {
                reader.close();
            }
        } catch (IOException | XMLStreamException e) {
            log.warn("Could not read XML root element from {}: {}", file, e.getMessage());
        }
        return false;
    }
}
