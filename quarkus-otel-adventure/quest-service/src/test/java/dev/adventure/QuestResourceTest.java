package dev.adventure;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
@WithTestResource(QuestResourceTest.ForgeStub.class)
class QuestResourceTest {

    private static final String TRACE_ID = "0123456789abcdef0123456789abcdef";

    @Test
    void carriesTheIncomingTraceToTheForge() {
        given()
                .header("traceparent", "00-" + TRACE_ID + "-0123456789abcdef-01")
                .when().get("/quests/start")
                .then().statusCode(200)
                .body(is("Quest Started! Acquired: Legendary Sword forged!"));
    }

    public static class ForgeStub implements QuarkusTestResourceLifecycleManager {
        private HttpServer server;

        @Override
        public Map<String, String> start() {
            try {
                server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            server.createContext("/forge", exchange -> {
                try (exchange) {
                    String parent = exchange.getRequestHeaders().getFirst("traceparent");
                    if (!"POST".equals(exchange.getRequestMethod()) || !"/forge".equals(exchange.getRequestURI().getPath())
                            || parent == null || !parent.startsWith("00-" + TRACE_ID + "-")) {
                        exchange.sendResponseHeaders(400, -1);
                        return;
                    }
                    byte[] sword = "Legendary Sword forged!".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "text/plain");
                    exchange.sendResponseHeaders(200, sword.length);
                    exchange.getResponseBody().write(sword);
                }
            });
            server.start();
            return Map.of("quarkus.rest-client.forge-api.url", "http://127.0.0.1:" + server.getAddress().getPort());
        }

        @Override
        public void stop() {
            server.stop(0);
        }
    }
}
