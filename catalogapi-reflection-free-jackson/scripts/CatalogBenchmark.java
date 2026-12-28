import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

import tools.jackson.databind.json.JsonMapper;

class CatalogBenchmark {
    private static final Path APP = Path.of("target/quarkus-app");
    private static final Pattern RATE = Pattern.compile("Requests/sec:\\s+([0-9.]+)");
    private static final Pattern STATUS = Pattern.compile("\\[(\\d{3})]\\s+(\\d+) responses");

    public static void main(String[] args) throws Exception {
        String mode = args[0];
        int port = Integer.parseInt(args[1]);
        String base = "http://127.0.0.1:" + port;
        try (var jar = new JarFile(APP.resolve("quarkus/generated-bytecode.jar").toFile())) {
            boolean generated = jar.getEntry("com/catalogapi/json/ProductSummary$quarkusjacksonserializer.class") != null;
            if (generated != mode.equals("reflection-free")) {
                throw new IllegalStateException("ProductSummary serializer does not match " + mode);
            }
        }
        try (var socket = new ServerSocket()) {
            socket.bind(new InetSocketAddress("127.0.0.1", port));
        }

        try (var client = HttpClient.newHttpClient()) {
            var command = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                    "-Dquarkus.http.host=127.0.0.1", "-Dquarkus.http.port=" + port, "-Dquarkus.profile=benchmark," + mode,
                    "-jar", APP.resolve("quarkus-run.jar").toString()).inheritIO();
            long start = System.nanoTime();
            Process server = command.start();
            Thread shutdown = new Thread(server::destroy);
            Runtime.getRuntime().addShutdownHook(shutdown);
            try {
                byte[] products = awaitProducts(client, server, base);
                IO.println(mode + " first HTTP 200 on /products in " + Duration.ofNanos(System.nanoTime() - start).toMillis() + " ms");
                checkBody("products", products);
                String url = base + "/products/summaries";
                checkBody("products-summaries", get(client, url));
                measure("warmup", url);
                for (int i = 1; i <= 3; i++) {
                    measure("sample " + i, url);
                }
            } finally {
                server.destroy();
                if (!server.waitFor(10, TimeUnit.SECONDS)) {
                    server.destroyForcibly().waitFor();
                }
                Runtime.getRuntime().removeShutdownHook(shutdown);
            }
        }
    }

    private static byte[] awaitProducts(HttpClient client, Process server, String base) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (server.isAlive() && System.nanoTime() < deadline) {
            try {
                return get(client, base + "/products");
            } catch (java.net.ConnectException starting) {
                Thread.sleep(25);
            }
        }
        throw new IllegalStateException("Catalog failed to start");
    }

    private static byte[] get(HttpClient client, String url) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5)).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new IOException(url + " returned " + response.statusCode());
        }
        return response.body();
    }

    private static void checkBody(String name, byte[] body) throws IOException {
        var reader = JsonMapper.shared();
        var expected = Files.readAllBytes(Path.of("src/test/resources/contracts", name + ".json"));
        if (!reader.readTree(expected).equals(reader.readTree(body))) {
            throw new IllegalStateException("Unexpected JSON for " + name);
        }
    }

    private static void measure(String label, String url) throws IOException, InterruptedException {
        var hey = new ProcessBuilder("hey", "-T", "application/json", "-z", "5s", "-c", "8", url).redirectErrorStream(true).start();
        String report = new String(hey.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        var rate = RATE.matcher(report);
        var status = STATUS.matcher(report);
        if (hey.waitFor() != 0 || !rate.find() || !status.find() || !status.group(1).equals("200")
                || report.contains("Error distribution:")) {
            throw new IOException(report);
        }
        String count = status.group(2);
        if (status.find()) {
            throw new IOException(report);
        }
        IO.println(label + "  " + rate.group(1) + " req/s  " + count + " HTTP 200");
    }
}
