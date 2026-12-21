package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDateTime;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import com.example.model.Product;

import io.quarkus.test.junit.QuarkusTest;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.exc.MismatchedInputException;

@QuarkusTest
class JacksonConfigTest {

    @Inject
    ObjectMapper mapper;

    @Test
    void writesCompactJsonWithoutNulls() {
        Product product = new Product();
        product.setCreatedAt(LocalDateTime.of(2024, 10, 15, 14, 30));
        String json = mapper.writeValueAsString(product);
        assertEquals("{\"created_at\":\"2024-10-15T14:30:00\"}", json);
    }

    @Test
    void ignoresUnknownProperties() {
        String json = """
                {"id":2,"name":"Tablet","category":"Electronics"}
                """;
        Product product = mapper.readValue(json, Product.class);
        assertEquals(2L, product.getId());
        assertEquals("Tablet", product.getName());
        assertFalse(mapper.valueToTree(product).has("category"));
    }

    record Stock(int quantity) {
    }

    @Test
    void acceptsNullAsZeroOnlyForALegacyReader() {
        String json = "{\"quantity\":null}";
        assertThrows(MismatchedInputException.class, () -> mapper.readValue(json, Stock.class));

        Stock legacy = mapper.readerFor(Stock.class)
                .without(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .readValue(json);
        assertEquals(0, legacy.quantity());
    }
}
