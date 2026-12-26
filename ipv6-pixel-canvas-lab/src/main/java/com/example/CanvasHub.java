package com.example;

import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.inject.Singleton;

import org.jboss.logging.Logger;

import io.quarkus.websockets.next.WebSocketConnection;

@Singleton
final class CanvasHub {
    private static final Logger LOG = Logger.getLogger(CanvasHub.class);
    private static final long TIMEOUT = Duration.ofSeconds(5).toNanos();
    private final Map<String, Viewer> viewers = new HashMap<>();
    private final CanvasState canvas;

    CanvasHub(CanvasState canvas) {
        this.canvas = canvas;
    }

    private static final class Viewer {
        final WebSocketConnection connection;
        String waitingFor;
        long sent;
        boolean missed;

        Viewer(WebSocketConnection connection) {
            this.connection = connection;
        }
    }

    synchronized void open(WebSocketConnection connection) {
        if (viewers.size() >= 16) {
            close(connection);
            return;
        }
        var viewer = new Viewer(connection);
        viewers.put(connection.id(), viewer);
        send(viewer, canvas.snapshot());
    }

    synchronized void remove(String id) {
        viewers.remove(id);
    }

    synchronized void acknowledge(String id, String sequence) {
        var viewer = viewers.get(id);
        if (viewer != null && sequence.equals(viewer.waitingFor)) {
            viewer.waitingFor = null;
        }
    }

    synchronized void tick() {
        var delta = canvas.advance();
        for (var viewer : List.copyOf(viewers.values())) {
            if (viewer.waitingFor != null) {
                viewer.missed |= delta != null;
                if (System.nanoTime() - viewer.sent > TIMEOUT) {
                    disconnect(viewer);
                }
            } else if (viewer.missed) {
                viewer.missed = false;
                send(viewer, canvas.snapshot());
            } else if (delta != null) {
                send(viewer, delta);
            }
        }
    }

    private void send(Viewer viewer, byte[] frame) {
        viewer.waitingFor = Long.toString(ByteBuffer.wrap(frame).getLong(1));
        viewer.sent = System.nanoTime();
        try {
            viewer.connection.sendBinary(frame).subscribe().with(ignored -> {}, failure -> disconnect(viewer));
        } catch (RuntimeException closed) {
            disconnect(viewer);
        }
    }

    private synchronized void disconnect(Viewer viewer) {
        if (viewers.remove(viewer.connection.id(), viewer)) {
            close(viewer.connection);
        }
    }

    private void close(WebSocketConnection connection) {
        try {
            connection.close().subscribe().with(ignored -> {}, error -> LOG.debug("Viewer closed", error));
        } catch (RuntimeException closed) {
            LOG.debug("Already closed", closed);
        }
    }

    synchronized String counts() {
        return canvas.counts() + "\nobservers=" + viewers.size();
    }
}
