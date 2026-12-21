package org.acme.logging;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.matchesPattern;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
public class LoggingResourceTest {
    @Test
    void scopesTheIdToOneRequest() {
        given().header("X-Request-ID", "guide-123").get("/logging/test")
                .then().statusCode(200).body(equalTo("guide-123"));
        given().get("/logging/test").then().statusCode(200).body(matchesPattern("[a-f0-9-]{36}"));
    }
}
