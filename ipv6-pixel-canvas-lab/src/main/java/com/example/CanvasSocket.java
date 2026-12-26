package com.example;

import io.quarkus.websockets.next.OnClose;
import io.quarkus.websockets.next.OnOpen;
import io.quarkus.websockets.next.OnTextMessage;
import io.quarkus.websockets.next.WebSocket;
import io.quarkus.websockets.next.WebSocketConnection;

@WebSocket(path = "/canvas")
public class CanvasSocket {
    private final CanvasHub hub;

    CanvasSocket(CanvasHub hub) {
        this.hub = hub;
    }

    @OnOpen
    void open(WebSocketConnection connection) {
        hub.open(connection);
    }

    @OnTextMessage
    void acknowledge(WebSocketConnection connection, String sequence) {
        hub.acknowledge(connection.id(), sequence);
    }

    @OnClose
    void close(WebSocketConnection connection) {
        hub.remove(connection.id());
    }
}
