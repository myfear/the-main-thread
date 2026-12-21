package org.acme.logging;

import static io.restassured.RestAssured.given;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.TestLog;
import io.quarkus.test.junit.QuarkusIntegrationTest;

@QuarkusIntegrationTest
public class LoggingResourceIT extends LoggingResourceTest {
    @Test
    void writesTheRequestIdToTheJsonFile(TestLog testLog) {
        String id = UUID.randomUUID().toString();
        given().header("X-Request-ID", id).get("/logging/test").then().statusCode(200).body(equalTo(id));

        Path log = testLog.getLogFilePath();
        await().until(() -> {
            if (!Files.exists(log)) {
                return false;
            }
            try (var lines = Files.lines(log)) {
                return lines.anyMatch(line -> line.contains("\"message\":\"Logs generated\"")
                        && line.contains("\"requestId\":\"" + id + "\""));
            }
        });
    }
}
