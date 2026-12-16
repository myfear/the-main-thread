package com.themainthread.measure;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedMethod;
import jdk.jfr.consumer.RecordingFile;

/** Offline analysis of the load generator's recording. All times are relative to the measured window. */
public final class ClientProfile {
    private static final String GC = "jdk.GarbageCollection";
    private static final String PAUSE = "jdk.GCPhasePause";
    private static final String SAFEPOINT = "Safepoint";
    private static final String COMPILATION = "jdk.Compilation";
    private static final String LOAD = "jdk.ThreadCPULoad";

    record Span(long start, long end) {
        Span {
            if (end < start) {
                throw new IllegalArgumentException("Reversed event interval");
            }
        }

        long nanos() {
            return end - start;
        }

        // Instantaneous observations at zero belong to the window. An interval ending at zero does not.
        Span clip(long window) {
            if (start >= window || (start == end ? start < 0 : end <= 0)) {
                return null;
            }
            return new Span(Math.max(0, start), Math.min(window, end));
        }
    }

    static long union(List<Span> spans) {
        long total = 0;
        long until = Long.MIN_VALUE;
        for (var span : spans.stream().sorted(Comparator.comparingLong(Span::start)).toList()) {
            if (span.end > until) {
                total += span.end - Math.max(until, span.start);
                until = span.end;
            }
        }
        return total;
    }

    private record Row(String event, Span span, long id, String thread, String detail, double cpuPct) {}

    private final Instant origin;
    private final long window;
    private final List<Row> rows = new ArrayList<>();
    private final Map<Long, Long> begins = new HashMap<>();
    private final Map<Long, Long> ends = new HashMap<>();
    private final Set<Long> compilerIds = new HashSet<>();
    private final Set<Long> activeCompilers = new HashSet<>();
    private long lostBytes;
    private long unpaired;

    private ClientProfile(Instant start, Instant end) throws IOException {
        origin = start;
        window = offset(end);
        if (window <= 0) {
            throw new IOException("Expected a positive client measurement window");
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 1) {
            throw new IllegalArgumentException("Expected a single trial directory");
        }
        analyze(Path.of(args[0]));
    }

    public static Properties analyze(Path dir) throws IOException {
        var run = new Properties();
        try (var input = Files.newInputStream(dir.resolve("run.properties"))) {
            run.load(input);
        }
        ClientProfile profile;
        try {
            profile = new ClientProfile(Instant.parse(run.getProperty("start", "")), Instant.parse(run.getProperty("end", "")));
        } catch (DateTimeParseException e) {
            throw new IOException("Missing or invalid client window in " + dir.resolve("run.properties"), e);
        }
        try (var recording = new RecordingFile(dir.resolve("client.jfr"))) {
            while (recording.hasMoreEvents()) {
                profile.collect(recording.readEvent());
            }
        }
        profile.pairSafepoints();
        if (profile.rows.isEmpty()) {
            throw new IOException("No client telemetry in the measurement window of " + dir);
        }
        var metrics = profile.metrics();
        metrics.setProperty("clientStart", run.getProperty("start"));
        metrics.setProperty("clientEnd", run.getProperty("end"));
        if (run.containsKey("latestDue")) {
            long due = profile.offset(Instant.parse(run.getProperty("latestDue")));
            long prepared = profile.offset(Instant.parse(run.getProperty("latestPrepared")));
            if (prepared < due && Double.parseDouble(run.getProperty("pacingMaxMs")) > 0) {
                throw new IOException("Invalid client preparation interval in " + dir);
            }
            Span late = new Span(due, Math.max(due, prepared));
            metrics.setProperty("clientLateGcPauseMs", ms(overlap(late, profile.intervals(PAUSE))));
            metrics.setProperty("clientLateSafepointMs", ms(overlap(late, profile.intervals(SAFEPOINT))));
            metrics.setProperty("clientLateCompilationMs", ms(overlap(late, profile.intervals(COMPILATION))));
        }
        profile.writeTimeline(dir.resolve("client-events.csv"));
        try (var output = Files.newOutputStream(dir.resolve("client-metrics.properties"))) {
            metrics.store(output, "Client intervals clipped to [start, end). Compilation durations are elapsed times.");
        }
        return metrics;
    }

    private long offset(Instant time) {
        return Duration.between(origin, time).toNanos();
    }

    // Intersect the longest preparation delay with each set of events. Concurrent compilers count once.
    static long overlap(Span delay, List<Span> spans) {
        return union(spans.stream().filter(s -> s.start < delay.end && delay.start < s.end)
                .map(s -> new Span(Math.max(s.start, delay.start), Math.min(s.end, delay.end))).toList());
    }

    private void collect(RecordedEvent event) {
        String type = event.getEventType().getName();
        long start = offset(event.getStartTime());
        long end = offset(event.getEndTime());
        // Recording order is not guaranteed. A safepoint can straddle either window boundary.
        if (type.equals("jdk.SafepointBegin")) {
            begins.put(event.getLong("safepointId"), start);
            return;
        }
        if (type.equals("jdk.SafepointEnd")) {
            ends.put(event.getLong("safepointId"), end);
            return;
        }
        // Identify compiler threads from the entire recording even if no compilation overlaps this window.
        var thread = event.getThread();
        if (type.equals(COMPILATION) && thread != null) {
            compilerIds.add(thread.getId());
        }
        var span = new Span(start, end).clip(window);
        if (span == null) {
            return;
        }
        String name = thread == null ? "" : thread.getJavaName();
        if (name == null) {
            name = thread.getOSName();
        }
        switch (type) {
            case GC, PAUSE -> {
                String detail = event.getString("name");
                if (type.equals(GC)) {
                    detail += " (" + event.getString("cause") + ")";
                }
                rows.add(new Row(type, span, event.getLong("gcId"), name, detail, Double.NaN));
            }
            case COMPILATION -> {
                if (thread != null) {
                    activeCompilers.add(thread.getId());
                }
                RecordedMethod method = event.getValue("method");
                String detail = event.getString("compiler");
                if (method != null) {
                    detail += " " + method.getType().getName() + "." + method.getName();
                }
                rows.add(new Row(type, span, event.getInt("compileId"), name, detail, Double.NaN));
            }
            case LOAD -> {
                double pct = 100 * (event.getDouble("user") + event.getDouble("system"));
                rows.add(new Row(type, span, thread == null ? -1 : thread.getId(), name, "", pct));
            }
            case "jdk.DataLoss" -> {
                long amount = event.getLong("amount");
                lostBytes += amount;
                rows.add(new Row(type, span, -1, name, amount + " bytes", Double.NaN));
            }
        }
    }

    private void pairSafepoints() {
        for (var entry : begins.entrySet()) {
            long start = entry.getValue();
            Long end = ends.remove(entry.getKey());
            if (end == null) {
                if (start >= 0 && start < window) {
                    unpaired++;
                }
                continue;
            }
            var span = new Span(start, end).clip(window);
            if (span != null) {
                rows.add(new Row(SAFEPOINT, span, entry.getKey(), "", "begin through release", Double.NaN));
            }
        }
        unpaired += ends.values().stream().filter(end -> end > 0 && end <= window).count();
    }

    private List<Span> intervals(String type) {
        return rows.stream().filter(row -> row.event.equals(type)).map(Row::span).toList();
    }

    private Properties metrics() {
        var result = new Properties();
        var pauses = intervals(PAUSE);
        var safepoints = intervals(SAFEPOINT);
        var compilations = intervals(COMPILATION);
        result.setProperty("clientGcCount", Long.toString(rows.stream().filter(row -> row.event.equals(GC))
                .mapToLong(Row::id).distinct().count()));
        durations(result, "clientGcPause", pauses);
        durations(result, "clientSafepoint", safepoints);
        // GC pauses are often contained in safepoints. The latter include time reaching the safepoint.
        var combined = new ArrayList<>(pauses);
        combined.addAll(safepoints);
        result.setProperty("clientPauseUnionMs", ms(union(combined)));
        result.setProperty("clientUnpairedSafepoints", Long.toString(unpaired));
        result.setProperty("clientDataLossBytes", Long.toString(lostBytes));

        // Elapsed compilation work can overlap on different compiler threads and with normal execution.
        result.setProperty("clientCompilerThreads", Integer.toString(activeCompilers.size()));
        result.setProperty("clientCompilationCount", Integer.toString(compilations.size()));
        result.setProperty("clientCompilationMs", ms(compilations.stream().mapToLong(Span::nanos).sum()));
        result.setProperty("clientCompilationWallMs", ms(union(compilations)));
        // JFR normalizes thread load to all active processors. These sparse observations are not CPU durations.
        var loads = rows.stream().filter(row -> row.event.equals(LOAD) && compilerIds.contains(row.id))
                .mapToDouble(Row::cpuPct).summaryStatistics();
        result.setProperty("clientCompilerLoadSamples", Long.toString(loads.getCount()));
        result.setProperty("clientCompilerThreadMaxPct", loads.getCount() == 0 ? "" : number(loads.getMax()));
        return result;
    }

    private static void durations(Properties result, String prefix, List<Span> spans) {
        result.setProperty(prefix + "Count", Integer.toString(spans.size()));
        result.setProperty(prefix + "Ms", ms(union(spans)));
        result.setProperty(prefix + "MaxMs", ms(spans.stream().mapToLong(Span::nanos).max().orElse(0)));
    }

    private void writeTimeline(Path file) throws IOException {
        rows.sort(Comparator.comparingLong(row -> row.span.start));
        try (var csv = Files.newBufferedWriter(file)) {
            csv.write("event,start,end,startMs,endMs,durationMs,id,thread,detail,threadCpuPct\n");
            for (var row : rows) {
                var span = row.span;
                csv.write(String.join(",", row.event, origin.plusNanos(span.start).toString(),
                        origin.plusNanos(span.end).toString(), ms(span.start), ms(span.end), ms(span.nanos()),
                        row.id == -1 ? "" : Long.toString(row.id), quoted(row.thread), quoted(row.detail),
                        Double.isNaN(row.cpuPct) ? "" : number(row.cpuPct)) + "\n");
            }
        }
    }

    private static String quoted(String value) {
        return value == null ? "" : "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static String ms(long nanos) {
        return number(nanos / 1e6);
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.6f", value);
    }
}
