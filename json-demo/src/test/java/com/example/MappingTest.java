package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.example.model.Product;
import com.example.model.ProductJ;
import com.example.service.JacksonService;
import com.example.service.JsonbService;
import com.example.service.JsonpService;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

@QuarkusTest
class MappingTest {
    @Inject
    JacksonService jackson;

    @Inject
    JsonbService jsonb;

    @Inject
    JsonpService jsonp;

    @Test
    void javaTimeAndTypeReferenceUseTheManagedMapper() {
        ProductJ product = jackson.fromJson("""
                {"name":"Mouse","unit_price":29.99,"colour":"grey","createdAt":"2026-12-21 08:04:02"}
                """);
        assertEquals(LocalDateTime.of(2026, 12, 21, 8, 4, 2), product.getCreatedAt());
        assertTrue(jackson.toJson(product).contains("\n"));
        Map<String, Object> fields = jackson.toMap(product);
        assertEquals(29.99, fields.get("unit_price"));
        assertEquals("2026-12-21 08:04:02", fields.get("createdAt"));
        assertFalse(fields.containsKey("internalCode"));
    }

    @Test
    void jsonpReadsTheProductWrittenByJsonb() {
        String json = jsonb.serializeProduct(jsonb.sampleProduct());
        Product product = jsonb.deserializeProduct(json);
        assertEquals(LocalDate.of(2024, 1, 15), product.getReleaseDate());
        assertEquals(50, product.getStockQuantity());
        assertEquals(Map.of("id", 1L, "name", "Laptop", "price", 999.99), jsonp.parseProductJson(json));
    }
}
