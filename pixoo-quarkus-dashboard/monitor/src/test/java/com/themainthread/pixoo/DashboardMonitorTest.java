package com.themainthread.pixoo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

class DashboardMonitorTest {
    @Test
    void pollsHealthAndMetricsIndependently() throws Exception {
        var health = new AtomicReference<>(new Reply(200, "{\"status\":\"UP\"}"));
        var metrics = new AtomicReference<>(new Reply(200, "# TYPE test gauge\ntest 1\n"));
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/app/q/health/ready", exchange -> health.get().send(exchange));
        server.createContext("/app/q/metrics", exchange -> metrics.get().send(exchange));
        server.start();
        var base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/app");
        try (var monitor = new DashboardMonitor(base, "/orders")) {
            assertEquals(Readiness.READY, monitor.poll().readiness());

            health.set(new Reply(503, "{\"status\":\"DOWN\",\"checks\":[{\"status\":\"UP\"}]}"));
            metrics.set(new Reply(200, """
                    http_server_requests_seconds_count{uri="/orders/failing",status="503"} 3
                    """));
            var down = monitor.poll();
            assertEquals(Readiness.DOWN, down.readiness());
            assertEquals(OptionalLong.of(3), down.errorsLastMinute());

            health.set(new Reply(503, "proxy unavailable"));
            assertEquals(Readiness.STALE, monitor.poll().readiness());

            health.set(new Reply(200, "{\"status\":\"UP\"}"));
            metrics.set(new Reply(404, "Not found"));
            var missingMetrics = monitor.poll();
            assertEquals(Readiness.READY, missingMetrics.readiness());
            assertTrue(missingMetrics.errorsLastMinute().isEmpty());
        } finally {
            server.stop(0);
        }
    }

    private record Reply(int code, String body) {
        void send(HttpExchange exchange) throws IOException {
            try (exchange) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(code, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        }
    }
}
