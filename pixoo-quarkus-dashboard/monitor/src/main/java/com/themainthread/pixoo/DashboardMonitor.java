package com.themainthread.pixoo;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import com.fasterxml.jackson.databind.ObjectMapper;

public final class DashboardMonitor implements AutoCloseable {
    private static final Duration TIMEOUT = Duration.ofSeconds(2);
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private final ObjectMapper json = new ObjectMapper();
    private final TrafficWindow traffic = new TrafficWindow();
    private final HttpRequest readinessRequest;
    private final HttpRequest metricsRequest;
    private final String routePrefix;

    public DashboardMonitor(URI base, String routePrefix) {
        if (base.getHost() == null || !("http".equalsIgnoreCase(base.getScheme())
                || "https".equalsIgnoreCase(base.getScheme())) || base.getRawQuery() != null
                || base.getRawFragment() != null) {
            throw new IllegalArgumentException("Expected an HTTP(S) application base URL");
        }
        if (!routePrefix.startsWith("/")) {
            throw new IllegalArgumentException("Route prefix must start with /");
        }
        this.routePrefix = routePrefix.length() > 1 && routePrefix.endsWith("/")
                ? routePrefix.substring(0, routePrefix.length() - 1) : routePrefix;
        URI directory = URI.create(base.toString().endsWith("/") ? base.toString() : base + "/");
        readinessRequest = HttpRequest.newBuilder(directory.resolve("q/health/ready"))
                .header("Accept", "application/json").timeout(TIMEOUT).build();
        metricsRequest = HttpRequest.newBuilder(directory.resolve("q/metrics"))
                .header("Accept", "text/plain").timeout(TIMEOUT).build();
    }

    public DashboardSnapshot poll() throws InterruptedException {
        Readiness readiness = readReadiness();
        try {
            var response = client.send(metricsRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() == 200) {
                var counters = HttpCounters.parse(response.body(), routePrefix);
                return traffic.update(readiness, counters, System.nanoTime());
            }
        } catch (IOException ignored) {
            // Represent missed readings as gaps, then try again on the next poll.
        }
        return traffic.missing(readiness);
    }

    private Readiness readReadiness() throws InterruptedException {
        try {
            var response = client.send(readinessRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            var body = json.readTree(response.body());
            if (body != null) {
                String status = body.path("status").asText();
                if (response.statusCode() == 200 && status.equals("UP")) {
                    return Readiness.READY;
                }
                if (response.statusCode() == 503 && status.equals("DOWN")) {
                    return Readiness.DOWN;
                }
            }
        } catch (IOException ignored) {
            // A timeout, invalid JSON or an unavailable endpoint leaves readiness unknown.
        }
        return Readiness.STALE;
    }

    @Override
    public void close() {
        client.close();
    }
}
