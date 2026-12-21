package com.example;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

@QuarkusTest
class JsonResourceTest {
    @Test
    void jsonbUsesItsOwnPropertyNamesAndDateFormat() {
        given().get("/api/json/jsonb/product").then().statusCode(200)
                .body("stock_quantity", equalTo(50))
                .body("price", equalTo(999.99F))
                .body("releaseDate", equalTo("2024-01-15"));
    }

    @Test
    void jsonpPreservesTheNestedObjectWhenChangingThePrice() {
        String product = given().get("/api/json/jsonp/product").then().statusCode(200)
                .body("metadata.featured", equalTo(true))
                .body("metadata.tags[1]", equalTo("computers"))
                .extract().asString();

        given().contentType(ContentType.JSON).body(product).queryParam("percent", 20)
                .post("/api/json/jsonp/discount").then().statusCode(200)
                .body("price", equalTo(479.992F))
                .body("discount_applied", equalTo(20F))
                .body("metadata.featured", equalTo(true));
    }

    @Test
    void jacksonAppliesAnnotationsAndBuilderSettingsToRest() {
        given().get("/api/products/7").then().statusCode(200)
                .body(containsString("\n"))
                .body("id", equalTo(7))
                .body("unit_price", equalTo(999.99F))
                .body("stock_quantity", equalTo(50))
                .body("createdAt", matchesPattern("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}"))
                .body("$", not(hasKey("internalCode")));
        given().get("/api/products").then().statusCode(200)
                .body("[1].name", equalTo("Mouse"));
    }

    @Test
    void jacksonIgnoresAdditionalFieldsButTheResourceRequiresUnitPrice() {
        given().contentType(ContentType.JSON).body("""
                {"name":"Mouse","unit_price":29.99,"colour":"grey"}
                """).post("/api/products").then().statusCode(200)
                .body("name", equalTo("Mouse"))
                .body("price", equalTo(29.99F));

        given().contentType(ContentType.JSON).body("""
                {"name":"Mouse","price":29.99}
                """).post("/api/products").then().statusCode(400);
    }
}
