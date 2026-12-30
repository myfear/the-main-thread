package org.acme;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.quarkus.test.junit.main.QuarkusMainIntegrationTest;
import io.quarkus.test.junit.main.QuarkusMainLauncher;

@QuarkusMainIntegrationTest
class WorkflowIT {
    private static final Path SCENARIOS = Path.of("../scenarios").toAbsolutePath().normalize();

    @Test
    void publishesOnlyAfterReapproval(QuarkusMainLauncher launcher, @TempDir Path output) throws IOException {
        var run = launcher.launch(SCENARIOS.resolve("stale.txt").toString(), output.toString());
        assertEquals(0, run.exitCode(), run.getOutput());
        assertArrayEquals(Files.readAllBytes(SCENARIOS.resolve("stale.trace")),
                Files.readAllBytes(output.resolve("trace.txt")));
        assertArrayEquals(new byte[] { 'B' }, Files.readAllBytes(output.resolve("published.txt")));
    }

    @Test
    void rejectsStalePublication(QuarkusMainLauncher launcher, @TempDir Path output) throws IOException {
        var run = launcher.launch(SCENARIOS.resolve("prefix.txt").toString(), output.toString());
        assertEquals(0, run.exitCode(), run.getOutput());
        assertArrayEquals(Files.readAllBytes(SCENARIOS.resolve("prefix.trace")),
                Files.readAllBytes(output.resolve("trace.txt")));
        assertFalse(Files.exists(output.resolve("published.txt")));
    }
}
