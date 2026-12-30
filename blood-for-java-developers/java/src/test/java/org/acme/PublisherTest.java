package org.acme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PublisherTest {
    @Test
    void savesWithTheSuppliedClock() throws IOException {
        Instant now = Instant.parse("2026-01-02T03:04:05Z");
        Clock clock = Clock.fixed(now, ZoneOffset.UTC);
        Map<Path, String> files = new HashMap<>();
        Publisher publisher = new Publisher(clock, files::put);
        Path path = Path.of("note");

        assertEquals(now, publisher.saveNote(path, "hi"));
        assertEquals("hi", files.get(path));
    }

    @Test
    void failedSaveDoesNotReturnATimestamp() {
        Publisher publisher = new Publisher(Clock.systemUTC(), (path, body) -> {
            throw new IOException("disk full");
        });
        var error = assertThrows(IOException.class, () -> publisher.saveNote(Path.of("note"), "hi"));
        assertEquals("disk full", error.getMessage());
    }

    @Test
    void replacesLongerFile(@TempDir Path dir) throws IOException {
        Path path = Files.writeString(dir.resolve("note"), "longer");
        new FileRepository().replace(path, "B");
        assertEquals("B", Files.readString(path));
    }

    @Test
    void cleansUpWhenRenameFails(@TempDir Path dir) throws IOException {
        Path target = Files.createDirectory(dir.resolve("note"));
        Path original = Files.writeString(target.resolve("original"), "first");
        assertThrows(IOException.class, () -> new FileRepository().replace(target, "second"));
        assertEquals("first", Files.readString(original));
        try (var entries = Files.list(dir)) {
            assertEquals(1, entries.count());
        }
    }
}
