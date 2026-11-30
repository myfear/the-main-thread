package com.themainthread.invoice;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.sun.net.httpserver.HttpServer;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;

public class FraudApiResource implements QuarkusTestResourceLifecycleManager {

    private HttpServer server;

    @Override
    public Map<String, String> start() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                String query = exchange.getRequestURI().getRawQuery();
                boolean matches = "GET".equals(exchange.getRequestMethod())
                        && "/risk".equals(exchange.getRequestURI().getPath())
                        && query != null
                        && query.startsWith("vendor=")
                        && !query.contains("&")
                        && "Acme & Sons".equals(URLDecoder.decode(query.substring(7), StandardCharsets.UTF_8));
                byte[] body = (matches ? "{\"score\":0.93}" : "{\"error\":\"unexpected request\"}")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(matches ? 200 : 404, body.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(body);
                } finally {
                    exchange.close();
                }
            });
            server.start();
            return Map.of("%test.quarkus.rest-client.fraud-api.url", "http://127.0.0.1:" + server.getAddress().getPort());
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    @Override
    public void stop() {
        if (server != null) {
            server.stop(0);
        }
    }
}
