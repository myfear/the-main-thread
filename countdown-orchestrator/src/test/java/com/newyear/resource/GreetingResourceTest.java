package com.newyear.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;

@QuarkusTest
public class GreetingResourceTest {
    @TestHTTPResource("/ws/globe")
    URI endpoint;

    @Test
    void rejectsUnknownZone() {
        given().contentType(ContentType.JSON).body("""
                {"senderName":"Ada","recipientName":"Jo","recipientTimezone":"Unknown/City"}
                """).when().post("/api/greetings").then().statusCode(400)
                .body("error", equalTo("Unknown recipientTimezone"));
    }

    @Test
    void rejectsInvalidTestDelay() {
        given().contentType(ContentType.JSON).body("""
                {"senderName":"Ada","recipientName":"Jo","recipientTimezone":"Asia/Tokyo",
                 "testMode":true,"testDelaySeconds":0}
                """).when().post("/api/greetings").then().statusCode(400);
    }

    @Test
    void postsGreetingAndReceivesNotificationAfterCommit() throws Exception {
        CompletableFuture<String> message = new CompletableFuture<>();
        try (HttpClient client = HttpClient.newHttpClient()) {
            URI globe = URI.create(endpoint.toString().replaceFirst("^http", "ws"));
            WebSocket socket = client.newWebSocketBuilder().buildAsync(globe, new WebSocket.Listener() {
                private final StringBuilder buffer = new StringBuilder();

                @Override
                public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
                    buffer.append(data);
                    if (last) {
                        message.complete(buffer.toString());
                    }
                    ws.request(1);
                    return null;
                }
            }).get(10, TimeUnit.SECONDS);
            try {
                long id = given().contentType(ContentType.JSON).body("""
                        {"senderName":"Ada","recipientName":"Jo","recipientTimezone":"Asia/Tokyo",
                         "message":"Happy New Year!","testMode":true,"testDelaySeconds":2}
                        """).when().post("/api/greetings").then().statusCode(201)
                        .body("delivered", equalTo(false), "quartzJobId", notNullValue())
                        .extract().jsonPath().getLong("id");
                JsonPath event = new JsonPath(message.get(20, TimeUnit.SECONDS));
                assertEquals(id, event.getLong("id"));
                assertEquals("GREETING_DELIVERED", event.getString("type"));
                assertEquals("Asia/Tokyo", event.getString("timezone"));
                assertEquals("Happy New Year!", event.getString("message"));
                assertNotNull(event.getString("timestamp"));
                String greeting = "find { it.id == " + id + " }";
                given().when().get("/api/greetings").then().statusCode(200)
                        .body(greeting + ".delivered", equalTo(true), greeting + ".deliveredAt", notNullValue());
            } finally {
                socket.abort();
            }
        }
    }
}
