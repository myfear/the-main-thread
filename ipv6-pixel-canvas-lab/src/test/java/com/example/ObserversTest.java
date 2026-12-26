package com.example;

import static com.example.Fixtures.CYAN;
import static com.example.Fixtures.PINK;
import static com.example.Fixtures.request;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import java.net.http.HttpClient;
import java.nio.ByteBuffer;
import java.util.concurrent.TimeUnit;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import com.example.BrowserTest.Viewer;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class ObserversTest {
    @TestHTTPResource
    URI base;

    @Inject
    CanvasState canvas;

    @Test
    void disconnectsAViewerThatNeverAcknowledges() throws Exception {
        try (var http = HttpClient.newHttpClient(); var stalled = new Viewer(http, base)) {
            var snapshot = stalled.next();
            assertEquals(0, snapshot.get(0));
            assertEquals(1000, stalled.closed.get(9, TimeUnit.SECONDS));
        }
    }

    @Test
    void withheldAckCausesSnapshotAndReconnectDoesNotLoseChanges() throws Exception {
        try (var http = HttpClient.newHttpClient();
                var first = new Viewer(http, base);
                var slow = new Viewer(http, base)) {
            var initial = first.next();
            var held = slow.next();
            assertEquals(initial.getLong(1), held.getLong(1));
            first.ack(initial);
            canvas.receive(request(PINK), 60);
            var update = first.next();
            assertEquals(initial.getLong(1) + 1, update.getLong(1));
            // An ACK that crossed a tick can also legitimately produce a full snapshot.
            assertEquals(PINK.argb(), color(update, 10, 20));
            first.ack(update);
            canvas.receive(request(CYAN), 60);
            var second = first.next();
            assertEquals(update.getLong(1) + 1, second.getLong(1));
            assertEquals(CYAN.argb(), color(second, 11, 21));
            slow.ack(held);
            var resync = slow.next();
            assertEquals(0, resync.get(0));
            assertEquals(second.getLong(1), resync.getLong(1));
            assertEquals(PINK.argb(), color(resync, 10, 20));
            assertEquals(CYAN.argb(), color(resync, 11, 21));
            try (var reopened = new Viewer(http, base)) {
                assertEquals(resync, reopened.next());
            }
        }
    }

    private int color(ByteBuffer frame, int x, int y) {
        int index = y * 128 + x;
        if (frame.get(0) == 0) {
            return frame.getInt(13 + 4 * index);
        }
        assertEquals(1, frame.get(0));
        assertEquals(index, frame.getInt(13));
        return frame.getInt(17);
    }
}
