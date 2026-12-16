package com.themainthread.measure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.themainthread.measure.ClientProfile.Span;

import jdk.jfr.Configuration;
import jdk.jfr.Event;
import jdk.jfr.FlightRecorder;
import jdk.jfr.Name;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordingFile;

class ClientProfileTest {
    @TempDir
    Path trial;

    @Test
    void settingsUseAvailableEventsAndIncludeBriefPausesAndCompilations() throws Exception {
        var settings = Configuration.create(Path.of("client.jfc")).getSettings();
        var events = FlightRecorder.getFlightRecorder().getEventTypes().stream().map(t -> t.getName()).toList();
        for (String type : List.of("jdk.GarbageCollection", "jdk.GCPhasePause", "jdk.SafepointBegin",
                "jdk.SafepointEnd", "jdk.Compilation", "jdk.ThreadCPULoad", "jdk.DataLoss")) {
            assertTrue(events.contains(type), type);
            assertEquals("true", settings.get(type + "#enabled"));
            if (!type.equals("jdk.ThreadCPULoad") && !type.equals("jdk.DataLoss")) {
                assertEquals("0 ms", settings.get(type + "#threshold"));
            }
        }
        assertEquals("1 s", settings.get("jdk.ThreadCPULoad#period"));
    }

    @Test
    void clipsIntervalsAndPointsToAHalfOpenWindow() {
        assertEquals(new Span(0, 4), new Span(-3, 4).clip(10));
        assertEquals(new Span(4, 10), new Span(4, 13).clip(10));
        assertEquals(new Span(0, 10), new Span(-3, 13).clip(10));
        assertEquals(new Span(0, 0), new Span(0, 0).clip(10));
        assertNull(new Span(-3, 0).clip(10));
        assertNull(new Span(10, 12).clip(10));
        assertNull(new Span(10, 10).clip(10));
        assertThrows(IllegalArgumentException.class, () -> new Span(5, 3));
    }

    @Test
    void limitsConcurrentCompilerIntervalsToThePreparationDelay() {
        var spans = List.of(new Span(0, 3), new Span(5, 9), new Span(8, 10), new Span(12, 20));
        assertEquals(5, ClientProfile.overlap(new Span(2, 9), spans));
        assertEquals(0, ClientProfile.overlap(new Span(3, 5), spans));
        assertEquals(0, ClientProfile.overlap(new Span(8, 8), spans));
    }

    @Test
    void countsOverlappingIntervalsOnceRegardlessOfInputOrder() {
        assertEquals(0, ClientProfile.union(List.of()));
        assertEquals(14, ClientProfile.union(List.of(new Span(11, 12), new Span(0, 5), new Span(2, 4),
                new Span(4, 10), new Span(11, 15), new Span(0, 5))));
    }

    // Controlled event intervals let the same test run without relying on GC heuristics or JIT decisions.
    @Name("jdk.GarbageCollection")
    static class Collection extends Event {
        int gcId = 7;
        String name = "Collector";
        String cause = "Test";
    }

    @Name("jdk.GCPhasePause")
    static class Pause extends Event {
        int gcId = 7;
        String name = "Pause, \"nested\"";
    }

    @Name("jdk.SafepointBegin")
    static class Begin extends Event {
        long safepointId = 3;
    }

    @Name("jdk.SafepointEnd")
    static class End extends Event {
        long safepointId = 3;
    }

    @Name("jdk.Compilation")
    static class Compilation extends Event {
        int compileId;
        String compiler = "test";
        String method;
    }

    @Name("jdk.ThreadCPULoad")
    static class Load extends Event {
        float user = 0.125f;
        float system = 0.0625f;
    }

    @Test
    void readsARecordingAndSeparatesConcurrentCompilationFromNestedPauses() throws Exception {
        Path recording = trial.resolve("client.jfr");
        try (var jfr = new Recording()) {
            jfr.enable(Collection.class);
            jfr.enable(Pause.class);
            jfr.enable(Begin.class);
            jfr.enable(End.class);
            jfr.enable(Compilation.class);
            jfr.enable(Load.class);
            jfr.start();
            var collection = new Collection();
            collection.begin();
            new Begin().commit();
            var first = new Compilation();
            first.begin();
            var second = new Compilation();
            second.compileId = 1;
            second.begin();
            var pause = new Pause();
            pause.begin();
            Thread.sleep(2);
            new Load().commit();
            var unmatched = new Begin();
            unmatched.safepointId = 4;
            unmatched.commit();
            Thread.sleep(2);
            pause.commit();
            first.commit();
            second.commit();
            new End().commit();
            collection.commit();
            jfr.stop();
            jfr.dump(recording);
        }

        var event = RecordingFile.readAllEvents(recording).stream()
                .filter(e -> e.getEventType().getName().equals("jdk.GCPhasePause")).findFirst().orElseThrow();
        var start = event.getStartTime().plusNanos(1);
        var end = event.getEndTime().minusNanos(1);
        window(start, end);
        Files.writeString(trial.resolve("run.properties"), "latestDue=" + start + "\nlatestPrepared=" + end + "\n",
                java.nio.file.StandardOpenOption.APPEND);
        var metrics = ClientProfile.analyze(trial);
        long nanos = Duration.between(start, end).toNanos();
        String elapsed = String.format(Locale.ROOT, "%.6f", nanos / 1e6);
        assertEquals("1", metrics.getProperty("clientGcCount"));
        assertEquals("1", metrics.getProperty("clientGcPauseCount"));
        assertEquals("1", metrics.getProperty("clientSafepointCount"));
        assertEquals("1", metrics.getProperty("clientUnpairedSafepoints"));
        assertEquals(elapsed, metrics.getProperty("clientGcPauseMaxMs"));
        assertEquals(elapsed, metrics.getProperty("clientSafepointMs"));
        assertEquals(elapsed, metrics.getProperty("clientPauseUnionMs"));
        assertEquals(start.toString(), metrics.getProperty("clientStart"));
        assertEquals(end.toString(), metrics.getProperty("clientEnd"));
        assertEquals(elapsed, metrics.getProperty("clientLateGcPauseMs"));
        assertEquals(elapsed, metrics.getProperty("clientLateSafepointMs"));
        assertEquals(elapsed, metrics.getProperty("clientLateCompilationMs"));
        assertEquals("2", metrics.getProperty("clientCompilationCount"));
        assertEquals(String.format(Locale.ROOT, "%.6f", 2 * nanos / 1e6), metrics.getProperty("clientCompilationMs"));
        assertEquals(elapsed, metrics.getProperty("clientCompilationWallMs"));
        assertEquals("1", metrics.getProperty("clientCompilerThreads"));
        assertEquals("18.750000", metrics.getProperty("clientCompilerThreadMaxPct"));
        var csv = Files.readString(trial.resolve("client-events.csv"));
        assertTrue(csv.contains("Safepoint," + start + "," + end + ",0.000000," + elapsed));
        assertTrue(csv.contains("\"Pause, \"\"nested\"\"\""));
        assertTrue(Files.exists(trial.resolve("client-metrics.properties")));

        window(Instant.EPOCH, Instant.EPOCH.plusSeconds(5));
        assertThrows(IOException.class, () -> ClientProfile.analyze(trial));
    }

    @Test
    void rejectsEmptyWindowsAndMissingRecordings() throws IOException {
        window(Instant.EPOCH, Instant.EPOCH);
        assertThrows(IOException.class, () -> ClientProfile.analyze(trial));
        window(Instant.EPOCH, Instant.EPOCH.plusSeconds(5));
        assertThrows(IOException.class, () -> ClientProfile.analyze(trial));
    }

    private void window(Instant start, Instant end) throws IOException {
        Files.writeString(trial.resolve("run.properties"), "start=" + start + "\nend=" + end + "\n");
    }
}
