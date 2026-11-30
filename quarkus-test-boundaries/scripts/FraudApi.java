import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import com.sun.net.httpserver.HttpServer;

/** Local demo dependency for manual API requests. Tests start their own server. */
public class FraudApi {

    public static void main(String[] args) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 9099), 0);
        server.createContext("/risk", exchange -> {
            boolean matches = "GET".equals(exchange.getRequestMethod())
                    && "/risk".equals(exchange.getRequestURI().getPath());
            byte[] body = (matches ? "{\"score\":0.10}" : "{\"error\":\"unexpected request\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(matches ? 200 : 404, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            } finally {
                exchange.close();
            }
        });
        Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(0)));
        server.start();
        System.out.println("Demo fraud API: http://127.0.0.1:9099/risk (score 0.10); stop with Ctrl+C");
    }
}
