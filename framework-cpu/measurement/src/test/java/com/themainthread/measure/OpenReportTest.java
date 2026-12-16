package com.themainthread.measure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OpenReportTest {
    @TempDir
    Path root;

    @Test
    void dividesProcessCpuByActualValidatedQuotesAndChecksEveryPhase() {
        var p = trial("2-quarkus-indexed", 1);
        counts(p, "", 300_001);
        assertTrue(OpenReport.checks(p).isEmpty());
        assertEquals(15_000_000.0 / 300_001, Double.parseDouble(p.getProperty("totalMicros")), 0.000001);
        assertEquals("25.000", p.getProperty("serverPct"));
        assertEquals("10.000", p.getProperty("clientPct"));

        for (String phase : List.of("ramp.", "warmup.", "")) {
            var broken = (Properties) p.clone();
            broken.setProperty(phase + "successes", "1");
            assertTrue(OpenReport.checks(broken).contains("incomplete"), phase);
        }
        p.setProperty("sessionLimit", "true");
        assertTrue(OpenReport.checks(p).containsAll(List.of("incomplete", "session-limit")));
    }

    @Test
    void checksEveryClockAndRequiresMatchingClientTelemetryEvenInAnArchive() throws IOException {
        var runs = comparison();
        writeTrial(runs, "2-spring-indexed", 1);
        var dir = runs.resolve("1-2-spring-indexed");
        var p = Experiment.read(dir.resolve("run.properties"));
        for (String phase : List.of("ramp.", "warmup.", "")) {
            var broken = (Properties) p.clone();
            broken.setProperty(phase + "clockMismatches", "1");
            assertTrue(OpenReport.checks(broken).contains("client-clock"));
        }
        p.remove("latencyOrigin");
        assertTrue(OpenReport.checks(p).contains("client-clock"));

        var file = dir.resolve("client-metrics.properties");
        var metrics = Experiment.read(file);
        for (String key : List.of("clientEnd", "clientDataLossBytes", "clientUnpairedSafepoints")) {
            var broken = (Properties) metrics.clone();
            broken.setProperty(key, "1");
            write(file, broken);
            assertThrows(IOException.class, this::report);
            assertTrue(row("runs.csv", "1-2-spring-indexed,").contains(",client-telemetry,"));
        }
        write(file, metrics);
        Files.writeString(root.resolve("environment.txt"), "mode=comparison\n");
        assertThrows(IOException.class, this::report);
        assertTrue(row("runs.csv", "1-2-spring-indexed,").contains(",client-telemetry,"));
    }

    @Test
    void checksPressureThrottlingAndDeliveryIndependentlyOfResponseCorrectness() {
        var p = trial("2-spring-indexed", 1);
        counts(p, "", 301_500);
        p.setProperty("processNanos", "54000000000"); // Exactly 90% of two vCPUs.
        assertTrue(OpenReport.checks(p).isEmpty());
        counts(p, "", 301_501);
        p.setProperty("processNanos", "54000000001");
        p.setProperty("clientNanos", "84000000000"); // 70% is already outside the client budget.
        p.setProperty("pacing99Ms", "10");
        p.setProperty("serverThrottledUs", "1");
        p.setProperty("clientThrottled", "1");
        var flags = OpenReport.checks(p);
        assertFalse(flags.contains("incomplete"));
        assertTrue(flags.containsAll(List.of("arrivals", "pacing", "server-throttle", "client-throttle",
                "server-pressure", "client-pressure")));
        p.setProperty("end", "2026-01-01T00:00:31Z");
        assertTrue(OpenReport.checks(p).containsAll(List.of("window", "clock-step")));
        assertEquals("1000.000000", p.getProperty("wallMinusElapsedMs"));
    }

    @Test
    void rejectsAClockStepEvenWithThirtySecondsOnTheMonotonicTimer() throws IOException {
        var runs = comparison();
        writeTrial(runs, "2-spring-indexed", 1);
        var dir = runs.resolve("1-2-spring-indexed");
        var p = Experiment.read(dir.resolve("run.properties"));
        p.setProperty("end", "2026-01-01T00:06:30Z");
        var after = Experiment.read(dir.resolve("cpu-after.properties"));
        after.setProperty("instant", p.getProperty("end"));
        write(dir.resolve("run.properties"), p);
        write(dir.resolve("cpu-after.properties"), after);
        assertThrows(IOException.class, this::report);
        assertTrue(row("runs.csv", "1-2-spring-indexed,").contains(",clock-step+window,"));
    }

    @Test
    void requiresEffectiveMasksAffinityAndUnlimitedQuotaAtBothEnds() throws IOException {
        var p = trial("2-quarkus-indexed", 1);
        var before = root.resolve("cpu-before.properties");
        var after = root.resolve("cpu-after.properties");
        var raw = snapshot("2");
        write(before, raw);
        assertFalse(OpenReport.verified(root, p));
        write(after, raw);
        assertTrue(OpenReport.verified(root, p));
        for (Path file : List.of(before, after)) {
            for (String side : List.of("server", "client")) {
                for (String field : List.of(".cpuset.cpus.effective", ".Cpus_allowed_list", ".cpu.max")) {
                    var changed = (Properties) raw.clone();
                    String key = side + field;
                    changed.setProperty(key, field.equals(".cpu.max") ? "200000 100000" : "0-7");
                    write(file, changed);
                    assertFalse(OpenReport.verified(root, p), key);
                    changed.remove(key);
                    write(file, changed);
                    assertFalse(OpenReport.verified(root, p), "Missing " + key);
                    write(file, raw);
                }
            }
        }
    }

    @Test
    void rejectsCountersFromAnotherRunAndMalformedData() throws IOException {
        var runs = comparison();
        writeTrial(runs, "1-quarkus-indexed", 1);
        Path after = runs.resolve("1-1-quarkus-indexed/cpu-after.properties");
        var raw = Experiment.read(after);
        raw.setProperty("serverThrottled", "1");
        write(after, raw);
        assertThrows(IOException.class, this::report);
        assertTrue(row("runs.csv", "1-1-quarkus-indexed,").contains(",counters,"));
        raw.setProperty("serverThrottled", "invalid");
        write(after, raw);
        assertThrows(IOException.class, this::report);
        assertTrue(row("runs.csv", "1-1-quarkus-indexed,").contains(",unreadable,"));
    }

    @Test
    void distinguishesMissingTrialsFromDirectoriesWithoutData() throws IOException {
        var runs = comparison();
        writeTrial(runs, "2-spring-indexed", 1);
        Files.createDirectory(runs.resolve("2-2-spring-indexed"));
        assertThrows(IOException.class, this::report);
        assertTrue(Files.readString(root.resolve("report.md")).contains("Incomplete or flagged suite"));
        assertTrue(row("runs.csv", "2-2-spring-indexed,").contains("incomplete"));
        assertEquals("2,spring-indexed,50.000000,flagged,missing,1,,,", row("summary.csv", "2,spring-indexed,"));
    }

    @Test
    void aCompletedTrialWithConnectionWaitInvalidatesThePreviousMedian() throws IOException {
        var runs = comparison();
        assertEquals(12, OpenReport.groups().size());
        for (String group : OpenReport.groups()) {
            for (int round = 1; round <= 3; round++) {
                writeTrial(runs, group, round);
            }
        }
        report();
        assertEquals(37, Files.readAllLines(root.resolve("runs.csv")).size());
        assertEquals("2,quarkus-indexed,50.000000,70.000000,30.000000,3,50.0,30.0,70.0",
                row("summary.csv", "2,quarkus-indexed,"));

        var run = runs.resolve("2-2-quarkus-indexed/run.properties");
        var blocked = Experiment.read(run);
        blocked.setProperty("blockedNanos", "1");
        assertEquals(List.of("connection-wait"), OpenReport.checks(blocked));
        write(run, blocked);
        assertThrows(IOException.class, this::report);
        assertTrue(row("runs.csv", "2-2-quarkus-indexed,").contains(",connection-wait,"));
        assertEquals("2,quarkus-indexed,50.000000,flagged,30.000000,2,,,", row("summary.csv", "2,quarkus-indexed,"));
        assertTrue(row("summary.csv", "2,quarkus-indexed-loop,").endsWith(",3,50.0,30.0,70.0"));
    }

    private Path comparison() throws IOException {
        Files.writeString(root.resolve("environment.txt"), "mode=comparison\nclientTelemetry=summary\n");
        return Files.createDirectory(root.resolve("runs"));
    }

    private void report() throws IOException {
        OpenReport.main(new String[] { root.toString() });
    }

    private String row(String file, String prefix) throws IOException {
        return Files.readAllLines(root.resolve(file)).stream().filter(line -> line.startsWith(prefix))
                .findFirst().orElseThrow();
    }

    private static void writeTrial(Path runs, String group, int round) throws IOException {
        Path dir = Files.createDirectory(runs.resolve(round + "-" + group));
        var p = trial(group, round);
        write(dir.resolve("run.properties"), p);
        var telemetry = new Properties();
        telemetry.setProperty("clientStart", p.getProperty("start"));
        telemetry.setProperty("clientEnd", p.getProperty("end"));
        for (String key : List.of("clientDataLossBytes", "clientUnpairedSafepoints", "clientGcPauseCount",
                "clientSafepointCount", "clientCompilationCount")) {
            telemetry.setProperty(key, "0");
        }
        write(dir.resolve("client-metrics.properties"), telemetry);
        Files.writeString(dir.resolve("client-events.csv"), "event,start,end\n");
        var before = snapshot(p.getProperty("serverCpus"));
        var after = (Properties) before.clone();
        before.setProperty("instant", p.getProperty("start"));
        after.setProperty("instant", p.getProperty("end"));
        before.setProperty("serverNanos", "0");
        after.setProperty("serverNanos", p.getProperty("processNanos"));
        before.setProperty("mono", "0");
        after.setProperty("mono", p.getProperty("elapsedNanos"));
        for (String key : List.of("clientNanos", "serverUsageUs", "clientUsageUs", "serverThrottled",
                "serverThrottledUs", "clientThrottled", "clientThrottledUs")) {
            before.setProperty(key, "100");
            after.setProperty(key, Long.toString(100 + Long.parseLong(p.getProperty(key))));
        }
        write(dir.resolve("cpu-before.properties"), before);
        write(dir.resolve("cpu-after.properties"), after);
    }

    private static void write(Path file, Properties data) throws IOException {
        try (var out = Files.newOutputStream(file)) {
            data.store(out, "Synthetic trial");
        }
    }

    private static Properties snapshot(String cpus) {
        var raw = new Properties();
        String mask = cpus.equals("1") ? "0" : "0-" + (Integer.parseInt(cpus) - 1);
        for (String side : List.of("server", "client")) {
            String allowed = side.equals("server") ? mask : "4-7";
            raw.setProperty(side + ".cpuset.cpus.effective", allowed);
            raw.setProperty(side + ".Cpus_allowed_list", allowed);
            raw.setProperty(side + ".cpu.max", "max 100000");
        }
        return raw;
    }

    private static Properties trial(String group, int round) {
        var p = new Properties();
        String[] parts = group.split("-", 2);
        p.setProperty("case", parts[1]);
        p.setProperty("serverCpus", parts[0]);
        p.setProperty("clientCpus", "4");
        p.setProperty("round", Integer.toString(round));
        p.setProperty("profiled", "false");
        p.setProperty("complete", "true");
        p.setProperty("hyperfoil", "0.30.0");
        p.setProperty("latencyOrigin", "session.scheduledStartNanoTime");
        p.setProperty("targetRps", "10000");
        p.setProperty("seconds", "30");
        p.setProperty("warmupSeconds", "25");
        p.setProperty("planned", "300000");
        p.setProperty("pacing99Ms", "2.0");
        p.setProperty("elapsedNanos", "30000000000");
        p.setProperty("start", "2026-01-01T00:00:00Z");
        p.setProperty("end", "2026-01-01T00:00:30Z");
        p.setProperty("processNanos", List.of("15000000000", "21000000000", "9000000000").get(round - 1));
        p.setProperty("clientNanos", "12000000000");
        p.setProperty("clientUsageUs", "12000000");
        p.setProperty("serverUsageUs", Long.toString(Long.parseLong(p.getProperty("processNanos")) / 1000));
        for (String key : List.of("blockedNanos", "drainNanos", "serverThrottled", "clientThrottled",
                "serverThrottledUs", "clientThrottledUs")) {
            p.setProperty(key, "0");
        }
        counts(p, "ramp.", 10_000);
        counts(p, "warmup.", 200_000);
        counts(p, "", 300_000);
        return p;
    }

    private static void counts(Properties p, String phase, int count) {
        for (String key : List.of("issued", "requests", "responses", "successes")) {
            p.setProperty(phase + key, Integer.toString(count));
        }
        for (String key : List.of("errors", "invalid", "timeouts", "connectionErrors", "internalErrors")) {
            p.setProperty(phase + key, "0");
        }
        p.setProperty(phase + "sessionLimit", "false");
        p.setProperty(phase + "correct", "true");
        p.setProperty(phase + "clockMismatches", "0");
    }
}
