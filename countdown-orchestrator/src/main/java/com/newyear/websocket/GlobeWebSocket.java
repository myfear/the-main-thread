package com.newyear.websocket;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.jboss.logging.Logger;

import com.newyear.entity.ScheduledGreeting;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.json.Json;
import jakarta.websocket.OnClose;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import jakarta.websocket.server.ServerEndpoint;

@ServerEndpoint("/ws/globe")
@ApplicationScoped
public class GlobeWebSocket {
    private static final Logger LOG = Logger.getLogger(GlobeWebSocket.class);
    private final Set<Session> sessions = ConcurrentHashMap.newKeySet();

    @OnOpen
    public void onOpen(Session session) {
        sessions.add(session);
    }

    @OnClose
    public void onClose(Session session) {
        sessions.remove(session);
    }

    public void broadcast(@Observes(during = TransactionPhase.AFTER_SUCCESS) ScheduledGreeting greeting) {
        LOG.infof("Simulated delivery of greeting %d", greeting.id);
        String payload = Json.createObjectBuilder()
                .add("type", "GREETING_DELIVERED")
                .add("id", greeting.id)
                .add("timezone", greeting.recipientTimezone)
                .add("timestamp", greeting.deliveredAt.toString())
                .add("recipientName", greeting.recipientName)
                .add("message", greeting.message == null ? "" : greeting.message)
                .build().toString();
        for (Session session : sessions) {
            if (session.isOpen()) {
                session.getAsyncRemote().sendText(payload);
            }
        }
    }
}
