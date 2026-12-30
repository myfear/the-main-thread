package org.acme;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
class Publisher {
    private final Clock clock;
    private final Repository repository;

    Publisher(Clock clock, Repository repository) {
        this.clock = clock;
        this.repository = repository;
    }

    Instant saveNote(Path path, String content) throws IOException {
        Instant timestamp = clock.instant();
        repository.replace(path, content);
        return timestamp;
    }
}
