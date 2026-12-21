package com.example;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusIntegrationTest;

@QuarkusIntegrationTest
class ProductResourceIT {

    @Test
    void returnsCompactProductJson() {
        given().when().get("/products")
                .then().statusCode(200)
                .body("created_at", equalTo("2024-10-15T14:30:00"))
                .body("name", equalTo("Laptop"))
                .body(not(containsString("description")))
                .body(not(containsString("\n")));
    }

    @Test
    void dropsUnknownFieldsAndReadsSnakeCase() {
        given().contentType("application/json")
                .body("""
                        {"id":2,"name":"Tablet","created_at":"2024-10-15T14:30:00","category":"Electronics"}
                        """)
                .when().post("/products")
                .then().statusCode(200)
                .body("created_at", equalTo("2024-10-15T14:30:00"))
                .body("id", equalTo(2))
                .body(not(containsString("category")));
    }
}
