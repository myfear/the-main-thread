package com.themainthread.jeveration;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;

import tools.jackson.databind.ObjectMapper;

@ApplicationScoped
class WorkerClient {
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final JeverationConfig config;
    private final ObjectMapper json;

    WorkerClient(JeverationConfig config, ObjectMapper json) {
        this.config = config;
        this.json = json;
    }

    Reply infer(JobRequest request) throws IOException, InterruptedException {
        var post = HttpRequest.newBuilder(config.workerUrl().resolve("/" + request.operation().path))
                .header("Content-Type", "application/json")
                .header("Accept", "image/png")
                .timeout(Duration.ofSeconds(90))
                .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(request)))
                .build();
        var response = http.send(post, HttpResponse.BodyHandlers.limiting(
                HttpResponse.BodyHandlers.ofByteArray(), MAX_RESPONSE_BYTES));
        if (response.statusCode() != 200) {
            String detail = "";
            if (response.headers().firstValue("Content-Type").orElse("").startsWith("application/json")) {
                var error = json.readTree(response.body()).path("error").asString("");
                detail = error.isBlank() ? "" : ": " + error;
            }
            throw new IOException("Worker returned HTTP " + response.statusCode() + detail);
        }
        var headers = response.headers();
        String type = required(headers, "Content-Type").split(";", 2)[0].trim();
        if (!"image/png".equalsIgnoreCase(type)) {
            throw new IOException("Expected an image/png worker response");
        }
        var identity = new Identity(required(headers, "X-Worker-Instance"),
                required(headers, "X-Checkpoint-Revision"),
                Integer.parseInt(required(headers, "X-Pipeline-Loads")), required(headers, "X-Inference-Backend"));
        if (identity.pipelineLoads() < 1) {
            throw new IOException("Invalid worker pipeline load count");
        }
        return new Reply(identity, response.body());
    }

    private static String required(HttpHeaders headers, String name) throws IOException {
        return headers.firstValue(name).filter(value -> !value.isBlank())
                .orElseThrow(() -> new IOException("Worker response is missing " + name));
    }

    @PreDestroy
    void close() {
        http.shutdownNow();
    }

    record Identity(String instance, String checkpointRevision, int pipelineLoads, String backend) {
    }

    record Reply(Identity worker, byte[] png) {
    }
}
