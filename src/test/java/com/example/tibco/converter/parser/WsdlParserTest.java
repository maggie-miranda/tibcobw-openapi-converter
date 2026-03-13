package com.example.tibco.converter.parser;

import com.example.tibco.converter.model.OperationDefinition;
import com.example.tibco.converter.model.ParseContext;
import com.example.tibco.converter.model.ServiceDefinition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

class WsdlParserTest {

    private ParseContext ctx;
    private WsdlParser parser;

    @BeforeEach
    void setUp() {
        ctx    = new ParseContext();
        parser = new WsdlParser(ctx);
    }

    @Test
    void parsesOrderServiceName() {
        ServiceDefinition svc = parser.parse(wsdlPath("OrderService.wsdl"));

        assertThat(svc).isNotNull();
        assertThat(svc.getName()).isEqualTo("OrderService");
    }

    @Test
    void extractsAllOperations() {
        ServiceDefinition svc = parser.parse(wsdlPath("OrderService.wsdl"));

        assertThat(svc.getOperations())
                .extracting(OperationDefinition::getOperationId)
                .contains("getOrder", "listOrders", "createOrder", "updateOrderStatus", "cancelOrder");
    }

    @Test
    void soapBindingSetsSoapContentType() {
        ServiceDefinition svc = parser.parse(wsdlPath("OrderService.wsdl"));

        // OrderService uses a SOAP binding
        svc.getOperations().forEach(op ->
                assertThat(op.getRequestContentType()).isEqualTo("text/xml"));
    }

    @Test
    void extractsServerUrlFromSoapAddress() {
        ServiceDefinition svc = parser.parse(wsdlPath("OrderService.wsdl"));

        assertThat(svc.getServerUrls()).contains("http://localhost:8080/api/v1/orders");
    }

    @Test
    void parsesCustomerService() {
        ServiceDefinition svc = parser.parse(wsdlPath("CustomerService.wsdl"));

        assertThat(svc).isNotNull();
        assertThat(svc.getOperations()).isNotEmpty();
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static Path wsdlPath(String filename) {
        try {
            return Paths.get(Objects.requireNonNull(
                    WsdlParserTest.class.getClassLoader()
                            .getResource("samples/tibco-bw-project/wsdl/" + filename)).toURI());
        } catch (URISyntaxException e) {
            throw new RuntimeException(e);
        }
    }
}
