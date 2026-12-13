package com.themainthread.memory;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.BadRequestException;

@ApplicationScoped
class MemoryService {

    private static final Duration MARK_LIFETIME = Duration.ofHours(2);
    private static final int MAX_MARKS = 256;

    private final OpenSearchMemory store;
    private final MemoryConfig config;
    private final Map<String, Mark> marks = new HashMap<>();

    MemoryService(OpenSearchMemory store, MemoryConfig config) {
        this.store = store;
        this.config = config;
    }

    String capture(String sessionId, String stage, String text) throws IOException {
        if (sessionId == null || !sessionId.matches("[A-Za-z0-9_.:-]{1,128}") || stage == null
                || text == null || text.length() > 32_768) {
            throw new BadRequestException("Invalid capture request");
        }
        return switch (stage) {
            case "mark" -> mark(sessionId, text.lines().findFirst().orElse(""));
            case "stop", "compact" -> save(sessionId, text);
            default -> throw new BadRequestException("Unknown capture stage");
        };
    }

    private synchronized String mark(String sessionId, String line) {
        var decision = Decision.parse(line);
        if (decision.isEmpty()) {
            return "ignored";
        }
        Instant now = Instant.now();
        marks.values().removeIf(mark -> !mark.until().isAfter(now));
        if (marks.size() >= MAX_MARKS && !marks.containsKey(sessionId)) {
            return "busy";
        }
        marks.put(sessionId, new Mark(decision.get().fingerprint(), now.plus(MARK_LIFETIME)));
        return "marked";
    }

    private String save(String sessionId, String text) throws IOException {
        Mark mark;
        synchronized (this) {
            mark = marks.get(sessionId);
        }
        Instant now = Instant.now();
        if (mark == null || !mark.until().isAfter(now)) {
            return "ignored";
        }
        for (String line : text.lines().toList()) {
            var decision = Decision.parse(line);
            if (decision.isPresent() && decision.get().fingerprint().equals(mark.fingerprint())) {
                return store.save(decision.get(), now, config.retention()) ? "saved" : "already-handled";
            }
        }
        return "ignored";
    }

    List<OpenSearchMemory.HitNote> recall(String mode, String query) throws IOException {
        if ("startup".equals(mode)) {
            return store.search("hybrid", "project decision handoff", true, Instant.now());
        }
        if (mode == null || !List.of("hybrid", "bm25", "knn").contains(mode)
                || query == null || query.isBlank() || query.length() > 1024) {
            throw new BadRequestException("Invalid recall request");
        }
        return store.search(mode, Decision.redact(query), false, Instant.now());
    }

    void forget(String id) throws IOException {
        if (!id.matches(Decision.ID_PATTERN)) {
            throw new BadRequestException("Invalid decision ID");
        }
        store.forget(id);
    }

    private record Mark(String fingerprint, Instant until) {
    }
}
