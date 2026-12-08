package com.themainthread.tabc;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.runtime.Startup;

@Startup
@ApplicationScoped
class LabState {
    private final UUID instanceId = UUID.randomUUID();
    private final Instant startedAt = Instant.now();
    private final AtomicLong counter = new AtomicLong();

    UUID instanceId() {
        return instanceId;
    }

    Instant startedAt() {
        return startedAt;
    }

    long count() {
        return counter.get();
    }

    long increment() {
        return counter.incrementAndGet();
    }
}
