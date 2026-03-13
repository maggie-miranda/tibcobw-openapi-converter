package com.example.tibco.converter.model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

class ParseContextTest {

    private ParseContext ctx;

    @BeforeEach
    void setUp() { ctx = new ParseContext(); }

    @Test
    void registerAndResolveWithNamespace() {
        SchemaDefinition sd = SchemaDefinition.builder()
                .name("Order").type(SchemaDefinition.SchemaType.OBJECT)
                .namespace("http://example.com/types").sourceTypeName("Order")
                .build();
        ctx.registerSchema(sd);

        assertThat(ctx.resolveSchema("http://example.com/types", "Order")).isSameAs(sd);
    }

    @Test
    void resolveByLocalNameFallback() {
        SchemaDefinition sd = SchemaDefinition.builder()
                .name("Item").type(SchemaDefinition.SchemaType.OBJECT)
                .sourceTypeName("Item")
                .build();
        ctx.registerSchema(sd);

        // Unqualified key lookup
        assertThat(ctx.resolveSchema(null, "Item")).isSameAs(sd);
    }

    @Test
    void resolveUnknownReturnsNull() {
        assertThat(ctx.resolveSchema("http://example.com", "Unknown")).isNull();
    }

    @Test
    void warnAccumulatesMessages() {
        ctx.warn("first");
        ctx.warn("second");

        assertThat(ctx.getWarnings()).containsExactly("first", "second");
        assertThat(ctx.hasWarnings()).isTrue();
    }

    @Test
    void wsdlAndXsdIndexes() {
        ctx.indexWsdl("OrderService", Paths.get("OrderService.wsdl"));
        ctx.indexXsd("http://example.com/types", Paths.get("types.xsd"));

        assertThat(ctx.resolveWsdl("OrderService").getFileName().toString()).isEqualTo("OrderService.wsdl");
        assertThat(ctx.resolveXsd("http://example.com/types").getFileName().toString()).isEqualTo("types.xsd");
    }
}
