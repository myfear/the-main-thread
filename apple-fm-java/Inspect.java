//JAVA 25

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class Inspect {
    public static void main(String[] args) throws Exception {
        String base = System.getenv().getOrDefault("FM_BASE_URL", "http://127.0.0.1:1976/v1");
        if (!base.endsWith("/")) {
            base += "/";
        }
        URI api = URI.create(base);
        System.out.println("Java: " + System.getProperty("java.runtime.version"));
        System.out.println("OS: " + System.getProperty("os.name") + " " + System.getProperty("os.version"));
        System.out.println("Architecture: " + System.getProperty("os.arch"));
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            for (URI endpoint : new URI[] {api.resolve("../health"), api.resolve("models")}) {
                var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(10)).GET().build();
                var response = client.send(request, HttpResponse.BodyHandlers.ofString());
                System.out.println(endpoint + " -> " + response.statusCode());
                System.out.println(response.body());
                if (response.statusCode() != 200) {
                    throw new IllegalStateException("Endpoint check failed: " + endpoint);
                }
            }
        }
    }
}
