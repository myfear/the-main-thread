package dev.example;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class OrderResourceTest {
    private static final String ORDER = "/orders/42";

    @Test
    void rendersTheQuantityFieldInsideTheQuteForm() {
        given().get(ORDER).then()
                .statusCode(200).contentType("text/html")
                .body(containsString("<form method=\"post\">"))
                .body(containsString("name=\"quantity\""));
        given().get("/assets/quantity-picker.js").then().statusCode(200);
    }

    @Test
    void savesAValidQuantityAndRejectsInvalidUpdates() {
        try {
            given().formParam("quantity", "7").post(ORDER).then()
                    .statusCode(200).body(containsString("Saved quantity: 7"));
            for (String invalid : new String[] { "0", "100", "1.5", "text" }) {
                given().formParam("quantity", invalid).post(ORDER).then().statusCode(400);
            }
            given().get(ORDER).then().statusCode(200).body(containsString("value=\"7\""));
        } finally {
            given().formParam("quantity", "2").post(ORDER).then().statusCode(200);
        }
    }
}
