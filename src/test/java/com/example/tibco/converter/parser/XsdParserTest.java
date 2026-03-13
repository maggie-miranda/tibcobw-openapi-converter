package com.example.tibco.converter.parser;

import com.example.tibco.converter.model.ParseContext;
import com.example.tibco.converter.model.SchemaDefinition;
import com.example.tibco.converter.model.SchemaDefinition.SchemaType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

class XsdParserTest {

    private ParseContext ctx;
    private XsdParser parser;

    @BeforeEach
    void setUp() {
        ctx    = new ParseContext();
        parser = new XsdParser(ctx);
    }

    @Test
    void parsesEnumType() {
        List<SchemaDefinition> schemas = parseFixture("OrderTypes.xsd", "CommonTypes.xsd");

        SchemaDefinition orderStatus = schemas.stream()
                .filter(s -> "OrderStatus".equals(s.getName()))
                .findFirst().orElseThrow();

        assertThat(orderStatus.getType()).isEqualTo(SchemaType.ENUM);
        assertThat(orderStatus.getEnumValues())
                .contains("PENDING", "CONFIRMED", "SHIPPED", "DELIVERED", "CANCELLED");
    }

    @Test
    void parsesComplexTypeWithProperties() {
        List<SchemaDefinition> schemas = parseFixture("OrderTypes.xsd", "CommonTypes.xsd");

        SchemaDefinition orderItem = schemas.stream()
                .filter(s -> "OrderItem".equals(s.getName()))
                .findFirst().orElseThrow();

        assertThat(orderItem.getType()).isEqualTo(SchemaType.OBJECT);
        assertThat(orderItem.getProperties())
                .extracting(SchemaDefinition::getName)
                .contains("productId", "productName", "quantity", "unitPrice");
    }

    @Test
    void requiredPropertiesPopulatedFromMinOccurs() {
        List<SchemaDefinition> schemas = parseFixture("OrderTypes.xsd", "CommonTypes.xsd");

        SchemaDefinition orderItem = schemas.stream()
                .filter(s -> "OrderItem".equals(s.getName()))
                .findFirst().orElseThrow();

        // productId has minOccurs="0" → not required; productName has no minOccurs → required
        assertThat(orderItem.getRequiredProperties()).contains("productName", "quantity");
        assertThat(orderItem.getRequiredProperties()).doesNotContain("orderItemId");
    }

    @Test
    void schemasRegisteredInContext() {
        parseFixture("OrderTypes.xsd", "CommonTypes.xsd");

        assertThat(ctx.resolveSchema("http://example.com/order/types", "Order")).isNotNull();
        assertThat(ctx.resolveSchema("http://example.com/order/types", "OrderItem")).isNotNull();
    }

    @Test
    void parsesAllThreeFixtureXsds() {
        List<SchemaDefinition> schemas = parseFixture("CommonTypes.xsd", "OrderTypes.xsd", "CustomerTypes.xsd");
        assertThat(schemas).hasSizeGreaterThan(5);
        assertThat(ctx.getSchemaRegistry()).isNotEmpty();
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private List<SchemaDefinition> parseFixture(String... filenames) {
        Path dir = schemaDir();
        List<Path> paths = List.of(filenames).stream()
                .map(f -> dir.resolve(f))
                .toList();
        return parser.parse(paths);
    }

    private static Path schemaDir() {
        try {
            return Paths.get(Objects.requireNonNull(
                    XsdParserTest.class.getClassLoader()
                            .getResource("samples/tibco-bw-project/schemas")).toURI());
        } catch (URISyntaxException e) {
            throw new RuntimeException(e);
        }
    }
}
