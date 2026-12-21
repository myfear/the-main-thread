package com.noir;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
public class OrderAuditTest {
    @Test
    void routesOneCorrelatedEntryToTheAuditFile() throws IOException {
        String traceId = UUID.randomUUID().toString();
        given().contentType("application/json").header("X-Trace-Id", traceId)
                .body("""
                        {"orderId":"ord-trace","userId":"bob","amount":123.45}
                        """)
                .when().post("/orders").then().statusCode(200);

        try (var lines = Files.lines(Path.of("target/log/order-service/audit.log"))) {
            assertEquals(1, lines.filter(line -> line.contains("[" + traceId + "] AUDIT orderId=ord-trace userId=bob")).count());
        }
    }
}
