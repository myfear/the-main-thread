package com.themainthread.measure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.netty.buffer.Unpooled;

class OpenLoadTest {
    @Test
    void comparesOnlyTheDeliveredBytesWithoutConsumingTheBuffer() {
        var buf = Unpooled.copiedBuffer("xx549yy", StandardCharsets.UTF_8);
        try {
            var answer = "549".getBytes(StandardCharsets.UTF_8);
            assertTrue(OpenLoad.matches(answer, buf, 2, 3));
            assertFalse(OpenLoad.matches(answer, buf, 2, 2));
            assertFalse(OpenLoad.matches(answer, buf, 1, 3));
            assertFalse(OpenLoad.matches(answer, buf, 2, 4));
            assertEquals(0, buf.readerIndex());
        } finally {
            buf.release();
        }
    }

    @Test
    void allBodiesCanMatchEvenWhenTheSessionLimitInvalidatesThePhase() {
        var phase = new OpenLoad.Phase(100, 1);
        phase.origin = 10;
        phase.finished = 20;
        phase.end = 25;
        phase.stats.requestCount = 100;
        phase.stats.responseCount = 100;
        phase.issued.set(100);
        assertFalse(phase.correct());
        phase.valid.add(100);
        assertTrue(phase.correct());
        phase.clockMismatches.increment();
        assertFalse(phase.correct());
        phase.clockMismatches.reset();
        phase.limit = true;
        assertFalse(phase.correct());

        var p = new Properties();
        phase.record(p, "warmup.");
        assertEquals("true", p.getProperty("warmup.sessionLimit"));
        assertEquals("false", p.getProperty("warmup.correct"));
        assertEquals("100", p.getProperty("warmup.successes"));
        assertEquals("5", p.getProperty("warmup.drainNanos"));
    }

    @Test
    void aLateBodyKeepsItsOwnDeadlineWhenAnotherSessionOvertakesIt(@TempDir Path directory) throws IOException {
        var phase = new OpenLoad.Phase(100, 1);
        phase.issued.set(2);
        // The second session is prepared on time. The first is 12 ms late.
        phase.due[0] = 20_000_000;
        phase.starts[0] = 20_000_000;
        phase.due[1] = 10_000_000;
        phase.starts[1] = 22_000_000;
        var p = new Properties();
        phase.pacing(directory, p);
        assertEquals("12.0", p.getProperty("pacingMaxMs"));
        assertEquals("1970-01-01T00:00:00.010Z", p.getProperty("latestDue"));
        assertEquals("1970-01-01T00:00:00.022Z", p.getProperty("latestPrepared"));
    }

    @Test
    void pacingMatchesEachBodyToItsSessionAndCountsThosePastTheDeadline(@TempDir Path directory) throws IOException {
        var phase = new OpenLoad.Phase(100, 1);
        phase.issued.set(100);
        for (int i = 0; i < 100; i++) {
            phase.starts[99 - i] = i * 10_000_000L + 1_000_000;
            phase.due[99 - i] = i * 10_000_000L;
        }
        phase.starts[0] = 1_002_000_000;
        var p = new Properties();
        phase.pacing(directory, p);
        assertEquals("1.0", p.getProperty("pacing99Ms"));
        assertEquals("12.0", p.getProperty("pacingMaxMs"));
        assertEquals("1", p.getProperty("afterDeadline"));
        assertEquals(List.of("second,requestBodies", "0,99", "1,1"),
                Files.readAllLines(directory.resolve("arrivals.csv")));
    }
}
