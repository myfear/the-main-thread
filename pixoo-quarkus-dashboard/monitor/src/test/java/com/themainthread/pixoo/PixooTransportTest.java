package com.themainthread.pixoo;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.imageio.ImageIO;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.github.glaforge.jixoo.api.PixooClient;
import io.github.glaforge.jixoo.model.PixooFrame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PixooTransportTest {
    @Test
    void uploadsThePreviewPixelsWithoutChangingChannels(@TempDir Path directory) throws Exception {
        var frame = DashboardRenderer.render(new DashboardSnapshot(Readiness.READY,
                List.of(OptionalDouble.of(2), OptionalDouble.of(12)), OptionalLong.of(3)));
        var preview = directory.resolve("dashboard.png").toFile();
        assertTrue(ImageIO.write(frame, "png", preview));

        var mapper = new ObjectMapper();
        List<JsonNode> requests = new CopyOnWriteArrayList<>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/post", exchange -> {
            try (exchange) {
                requests.add(mapper.readTree(exchange.getRequestBody()));
                byte[] reply = "{\"error_code\":0}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, reply.length);
                exchange.getResponseBody().write(reply);
            }
        });
        server.start();
        try (var display = PixooClient.builder().ipAddress("127.0.0.1").port(server.getAddress().getPort())
                .autoSwitchToCustomChannel(false).build()) {
            assertTrue(display.sendFrame(PixooFrame.fromImage(frame, 10000)).isSuccess());
        } finally {
            server.stop(0);
        }

        assertEquals(List.of("Draw/ResetHttpGifId", "Draw/SendHttpGif"),
                requests.stream().map(request -> request.required("Command").asText()).toList());
        JsonNode uploaded = requests.getLast();
        assertEquals(64, uploaded.required("PicWidth").intValue());
        assertEquals(1, uploaded.required("PicNum").intValue());
        assertEquals(0, uploaded.required("PicOffset").intValue());
        assertEquals(10000, uploaded.required("PicSpeed").intValue());
        assertArrayEquals(rowMajorRgb(ImageIO.read(preview)), uploaded.required("PicData").binaryValue());
    }

    private static byte[] rowMajorRgb(BufferedImage preview) {
        byte[] bytes = new byte[preview.getWidth() * preview.getHeight() * 3];
        int next = 0;
        for (int y = 0; y < preview.getHeight(); y++) {
            for (int x = 0; x < preview.getWidth(); x++) {
                int pixel = preview.getRGB(x, y);
                bytes[next++] = (byte) (pixel >> 16);
                bytes[next++] = (byte) (pixel >> 8);
                bytes[next++] = (byte) pixel;
            }
        }
        return bytes;
    }
}
