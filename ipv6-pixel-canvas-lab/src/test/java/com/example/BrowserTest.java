package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class BrowserTest {
    @TestHTTPResource
    URI base;

    @Test
    void servesInspectorAndReadOnlyState() throws Exception {
        try (var http = HttpClient.newHttpClient()) {
            var html = http.send(HttpRequest.newBuilder(base).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, html.statusCode());
            assertTrue(html.body().contains("Pixel inspector"));
            var stats = HttpRequest.newBuilder(base.resolve("/stats"));
            var counts = http.send(stats.build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, counts.statusCode());
            assertTrue(counts.body().contains("capture=off"));
            var post = stats.POST(HttpRequest.BodyPublishers.ofString("paint")).build();
            assertEquals(405, http.send(post, HttpResponse.BodyHandlers.discarding()).statusCode());
            try (var viewer = new Viewer(http, base)) {
                var snapshot = viewer.next();
                assertEquals(0, snapshot.get(0));
                assertEquals(32781, snapshot.capacity());
                viewer.ack(snapshot);
            }
        }
    }

    static class Viewer implements WebSocket.Listener, AutoCloseable {
        private final ArrayBlockingQueue<byte[]> frames = new ArrayBlockingQueue<>(4);
        private final ByteArrayOutputStream chunks = new ByteArrayOutputStream();
        private final WebSocket socket;
        final CompletableFuture<Integer> closed = new CompletableFuture<>();

        Viewer(HttpClient http, URI base) {
            socket = http.newWebSocketBuilder()
                    .buildAsync(URI.create("ws://" + base.getAuthority() + "/canvas"), this).join();
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket socket, ByteBuffer buffer, boolean last) {
            var bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            chunks.writeBytes(bytes);
            if (last) {
                frames.add(chunks.toByteArray());
                chunks.reset();
            }
            socket.request(1);
            return null;
        }

        ByteBuffer next() throws InterruptedException {
            var bytes = frames.poll(4, TimeUnit.SECONDS);
            if (bytes == null) {
                throw new AssertionError("Missing WebSocket frame");
            }
            return ByteBuffer.wrap(bytes);
        }

        void ack(ByteBuffer frame) {
            socket.sendText(Long.toString(frame.getLong(1)), true).join();
        }

        @Override
        public CompletionStage<?> onClose(WebSocket socket, int code, String reason) {
            closed.complete(code);
            return null;
        }

        @Override
        public void close() {
            if (!closed.isDone() && !socket.isOutputClosed()) {
                socket.sendClose(WebSocket.NORMAL_CLOSURE, "done").join();
            }
        }
    }
}
