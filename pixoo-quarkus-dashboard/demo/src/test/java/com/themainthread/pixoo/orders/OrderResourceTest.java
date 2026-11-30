package com.themainthread.pixoo.orders;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

@QuarkusTest
class OrderResourceTest {
    @Test
    void failedOrderIsCountedWhileServiceStaysReady() {
        given().get("/orders").then().statusCode(200);
        given().get("/orders/failing").then().statusCode(503);
        given().get("/q/health/ready").then().statusCode(200).body("status", equalTo("UP"));

        String metrics = given().get("/q/metrics").then().statusCode(200).extract().asString();
        assertTrue(metrics.lines().anyMatch(line -> line.startsWith("http_server_requests_seconds_count{")
                && line.contains("uri=\"/orders/failing\"") && line.contains("status=\"503\"")),
                "Expected an HTTP timer count for the failed orders route");
    }
}
