package com.example.tibco.converter.mapper;

import com.example.tibco.converter.model.OperationDefinition;
import com.example.tibco.converter.model.ParameterDefinition;
import com.example.tibco.converter.model.ParameterDefinition.In;
import com.example.tibco.converter.model.SchemaDefinition;
import com.example.tibco.converter.model.SchemaDefinition.SchemaType;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.parameters.Parameter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OperationMapperTest {

    private OperationMapper mapper;

    @BeforeEach
    void setUp() { mapper = new OperationMapper(new SchemaMapper()); }

    @Test
    void basicFields() {
        OperationDefinition od = OperationDefinition.builder()
                .path("/orders").httpMethod("GET")
                .operationId("listOrders").summary("List orders")
                .build();
        od.addTag("orders");

        Operation op = mapper.toOasOperation(od);

        assertThat(op.getOperationId()).isEqualTo("listOrders");
        assertThat(op.getSummary()).isEqualTo("List orders");
        assertThat(op.getTags()).containsExactly("orders");
    }

    @Test
    void requestBodyUsesContentType() {
        SchemaDefinition body = SchemaDefinition.builder()
                .name("CreateOrderRequest").type(SchemaType.OBJECT).build();
        OperationDefinition od = OperationDefinition.builder()
                .path("/orders").httpMethod("POST").operationId("createOrder")
                .requestBody(body).requestContentType("application/json")
                .build();

        Operation op = mapper.toOasOperation(od);

        assertThat(op.getRequestBody()).isNotNull();
        assertThat(op.getRequestBody().getContent()).containsKey("application/json");
    }

    @Test
    void soapContentType() {
        SchemaDefinition body = SchemaDefinition.builder().type(SchemaType.OBJECT).build();
        OperationDefinition od = OperationDefinition.builder()
                .path("/soap").httpMethod("POST").operationId("soapOp")
                .requestBody(body).requestContentType("text/xml")
                .build();

        Operation op = mapper.toOasOperation(od);

        assertThat(op.getRequestBody().getContent()).containsKey("text/xml");
    }

    @Test
    void responsesIncludeDefaultFallback() {
        SchemaDefinition resp = SchemaDefinition.builder().type(SchemaType.OBJECT).build();
        OperationDefinition od = OperationDefinition.builder()
                .path("/orders/{id}").httpMethod("GET").operationId("getOrder")
                .build();
        od.addResponse(200, resp);

        Operation op = mapper.toOasOperation(od);

        assertThat(op.getResponses()).containsKeys("200", "default");
        assertThat(op.getResponses().get("default").getDescription()).isEqualTo("Unexpected error");
    }

    @Test
    void pathParameterIsRequired() {
        ParameterDefinition param = ParameterDefinition.builder()
                .name("orderId").in(In.PATH).required(true)
                .schema(SchemaDefinition.builder().type(SchemaType.STRING).build())
                .build();
        OperationDefinition od = OperationDefinition.builder()
                .path("/orders/{orderId}").httpMethod("GET").operationId("getOrder")
                .build();
        od.addParameter(param);

        Operation op = mapper.toOasOperation(od);

        Parameter p = op.getParameters().get(0);
        assertThat(p.getName()).isEqualTo("orderId");
        assertThat(p.getIn()).isEqualTo("path");
        assertThat(p.getRequired()).isTrue();
    }
}
