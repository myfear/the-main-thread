package com.themainthread.jeveration;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.restassured.path.json.JsonPath;

public class FixtureWorker implements QuarkusTestResourceLifecycleManager {
    private final CountDownLatch releaseRender = new CountDownLatch(1);
    private HttpServer server;

    @Override
    public Map<String, String> start() {
        try {
            byte[] mask = mask();
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/segment", exchange -> {
                try (exchange) {
                    var request = new JsonPath(exchange.getRequestBody());
                    if ("room-1".equals(request.getString("assetId"))) {
                        png(exchange, mask);
                    } else {
                        exchange.sendResponseHeaders(400, -1);
                    }
                }
            });
            server.createContext("/render", exchange -> {
                try (exchange) {
                    JsonPath body = new JsonPath(exchange.getRequestBody());
                    if (!"hold".equals(body.getString("prompt")) || body.getLong("seed") != 7) {
                        exchange.sendResponseHeaders(400, -1);
                        return;
                    }
                    if (!releaseRender.await(30, TimeUnit.SECONDS)) {
                        exchange.sendResponseHeaders(504, -1);
                        return;
                    }
                    // Deliberately return the mask where the caller expects a 512 × 512 RGB render.
                    png(exchange, mask);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
            server.start();
            return Map.of("jeveration.worker-url", "http://127.0.0.1:" + server.getAddress().getPort());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] mask() throws IOException {
        var image = new BufferedImage(384, 288, BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                image.getRaster().setSample(x, y, 0, x < 128 ? 8 : 11);
            }
        }
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    private static void png(HttpExchange exchange, byte[] bytes) throws IOException {
        var headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "image/png");
        headers.set("X-Worker-Instance", "10000000-0000-0000-0000-000000000001");
        headers.set("X-Checkpoint-Revision", "fixture");
        headers.set("X-Pipeline-Loads", "1");
        headers.set("X-Inference-Backend", "java-fixture");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    @Override
    public void inject(TestInjector injector) {
        injector.injectIntoFields(releaseRender, new TestInjector.MatchesType(CountDownLatch.class));
    }

    @Override
    public void stop() {
        releaseRender.countDown();
        if (server != null) {
            server.stop(0);
        }
    }
}
