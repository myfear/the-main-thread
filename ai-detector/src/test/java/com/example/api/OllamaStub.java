package com.example.api;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.example.service.EmbeddingService;
import com.sun.net.httpserver.HttpServer;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.restassured.path.json.JsonPath;

/** Deterministic vectors for the HTTP contract tests. No model is downloaded. */
public class OllamaStub implements QuarkusTestResourceLifecycleManager {
    private HttpServer server;

    @Override
    public Map<String, String> start() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/embed", exchange -> {
                try (exchange) {
                    var request = new JsonPath(exchange.getRequestBody());
                    List<String> input = request.getList("input");
                    if (!"POST".equals(exchange.getRequestMethod())
                            || !"mxbai-embed-large:335m".equals(request.getString("model"))
                            || input.size() != 3 || !EmbeddingService.OCEAN.equals(input.get(1))
                            || !EmbeddingService.TECHNOLOGY.equals(input.get(2))) {
                        exchange.sendResponseHeaders(400, -1);
                        return;
                    }
                    if ("Unavailable".equals(input.getFirst())) {
                        exchange.sendResponseHeaders(404, -1);
                        return;
                    }
                    String vector = switch (input.getFirst()) {
                        case EmbeddingService.OCEAN -> "[1,0]";
                        case EmbeddingService.TECHNOLOGY -> "[0,1]";
                        default -> "[1,1]";
                    };
                    byte[] body = """
                            {"model":"mxbai-embed-large:335m","embeddings":[%s,[1,0],[0,1]]}
                            """.formatted(vector).getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                }
            });
            server.start();
            return Map.of("quarkus.langchain4j.ollama.base-url", "http://127.0.0.1:" + server.getAddress().getPort());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void stop() {
        if (server != null) {
            server.stop(0);
        }
    }
}
