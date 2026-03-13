package com.example.tibco.converter.mapper;

import com.example.tibco.converter.model.SchemaDefinition;
import com.example.tibco.converter.model.SchemaDefinition.SchemaType;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.media.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SchemaMapperTest {

    private SchemaMapper mapper;

    @BeforeEach
    void setUp() { mapper = new SchemaMapper(); }

    @Test
    void objectSchemaWithRequiredProperties() {
        SchemaDefinition sd = SchemaDefinition.builder()
                .name("Order").type(SchemaType.OBJECT).build();
        SchemaDefinition id = SchemaDefinition.builder()
                .name("orderId").type(SchemaType.STRING).required(true).build();
        SchemaDefinition note = SchemaDefinition.builder()
                .name("note").type(SchemaType.STRING).required(false).build();
        sd.addProperty(id);
        sd.addProperty(note);

        Schema<?> result = mapper.toOasSchema(sd);

        assertThat(result).isInstanceOf(ObjectSchema.class);
        assertThat(result.getProperties()).containsKeys("orderId", "note");
        assertThat(result.getRequired()).containsExactly("orderId");
    }

    @Test
    void arraySchema() {
        SchemaDefinition items = SchemaDefinition.builder().type(SchemaType.STRING).build();
        SchemaDefinition sd = SchemaDefinition.builder()
                .name("tags").type(SchemaType.ARRAY).items(items).build();

        Schema<?> result = mapper.toOasSchema(sd);

        assertThat(result).isInstanceOf(ArraySchema.class);
        assertThat(((ArraySchema) result).getItems()).isInstanceOf(StringSchema.class);
    }

    @Test
    void enumSchema() {
        SchemaDefinition sd = SchemaDefinition.builder()
                .name("Status").type(SchemaType.ENUM).build();
        sd.addEnumValue("PENDING");
        sd.addEnumValue("CONFIRMED");

        Schema<?> result = mapper.toOasSchema(sd);

        assertThat(result).isInstanceOf(StringSchema.class);
        assertThat(result.getEnum()).extracting(Object::toString)
                .containsExactlyInAnyOrder("PENDING", "CONFIRMED");
    }

    @Test
    void refSchema() {
        SchemaDefinition sd = SchemaDefinition.builder()
                .type(SchemaType.REF).ref("#/components/schemas/Order").build();

        Schema<?> result = mapper.toOasSchema(sd);

        assertThat(result.get$ref()).isEqualTo("#/components/schemas/Order");
    }

    @ParameterizedTest
    @CsvSource({
            "STRING,  ,         StringSchema",
            "INTEGER, int32,    IntegerSchema",
            "NUMBER,  float,    NumberSchema",
            "BOOLEAN, ,         BooleanSchema"
    })
    void primitiveSchemas(SchemaType type, String format, String expectedClass) throws Exception {
        SchemaDefinition sd = SchemaDefinition.builder().type(type).format(format).build();
        Schema<?> result = mapper.toOasSchema(sd);

        Class<?> expected = Class.forName("io.swagger.v3.oas.models.media." + expectedClass);
        assertThat(result).isInstanceOf(expected);
        if (format != null && !format.isBlank()) {
            assertThat(result.getFormat()).isEqualTo(format);
        }
    }

    @Test
    void buildComponentsSkipsRefAndUnnamed() {
        SchemaDefinition named = SchemaDefinition.builder()
                .name("Order").type(SchemaType.OBJECT).build();
        SchemaDefinition unnamed = SchemaDefinition.builder()
                .type(SchemaType.OBJECT).build();
        SchemaDefinition ref = SchemaDefinition.builder()
                .name("Ref").type(SchemaType.REF).ref("#/components/schemas/Order").build();

        Components components = mapper.buildComponents(List.of(named, unnamed, ref));

        assertThat(components.getSchemas()).containsOnlyKeys("Order");
    }
}
