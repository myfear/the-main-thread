import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

final class MemoryHttp {

    static final ObjectMapper JSON = new ObjectMapper();

    private final URI endpoint;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();

    MemoryHttp() {
        endpoint = URI.create(System.getenv().getOrDefault("MEMORY_URL", "http://127.0.0.1:8187"));
        if (!"http".equals(endpoint.getScheme()) || !"127.0.0.1".equals(endpoint.getHost())
                || endpoint.getUserInfo() != null) {
            throw new IllegalArgumentException("MEMORY_URL must use HTTP on 127.0.0.1");
        }
    }

    JsonNode call(String method, String path, Object body) throws Exception {
        var builder = HttpRequest.newBuilder(endpoint.resolve("/memory" + path)).timeout(Duration.ofSeconds(5));
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        }
        var response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 && response.statusCode() != 204) {
            throw new IllegalStateException("Memory service HTTP " + response.statusCode());
        }
        return response.statusCode() == 204 ? JSON.nullNode() : JSON.readTree(response.body());
    }
}
