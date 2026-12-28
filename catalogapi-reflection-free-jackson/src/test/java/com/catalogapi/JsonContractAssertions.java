package com.catalogapi;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.restassured.http.ContentType;
import tools.jackson.databind.json.JsonMapper;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
abstract class JsonContractAssertions {

    @Order(1)
    @ParameterizedTest
    @ValueSource(strings = { "/products", "/products/1", "/products/summaries", "/catalog/payloads/demo", "/products/page" })
    void matchesOriginalJson(String route) throws IOException {
        String file = "/contracts/" + route.substring(1).replace('/', '-') + ".json";
        byte[] response = given().when().get(route).then()
                .statusCode(200).contentType(ContentType.JSON)
                .extract().asByteArray();

        JsonMapper reader = JsonMapper.shared();
        try (var original = getClass().getResourceAsStream(file)) {
            assertNotNull(original, file);
            assertEquals(reader.readTree(original), reader.readTree(response), route);
        }
    }

    // Insert the fifth product after comparing the four seeded rows.
    @Order(2)
    @Test
    void createAndUpdateProduct() {
        int id = given().contentType(ContentType.JSON)
                .body("""
                        {"sku":"SKU-NEW","name":"Test Lamp","priceCents":1999,"category":"lighting"}
                        """)
                .when().post("/products").then()
                .statusCode(201).body("id", notNullValue())
                .extract().path("id");

        given().contentType(ContentType.JSON)
                .body("""
                        {"sku":"SKU-NEW","name":"Test Lamp Pro","priceCents":2405,"category":"lighting"}
                        """)
                .when().put("/products/" + id).then()
                .statusCode(200)
                .body("name", equalTo("Test Lamp Pro"))
                .body("priceCents", equalTo(2405));

        given().when().get("/products/summaries").then()
                .statusCode(200)
                .rootPath("find { it.sku == 'SKU-NEW' }.price")
                .body("currency", equalTo("USD"))
                .body("amountMinor", equalTo(2405))
                .body("display", equalTo("USD 24.05"));
    }
}
