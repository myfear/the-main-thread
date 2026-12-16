package com.themainthread.measure;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Analyze one Hyperfoil suite. A failed trial stays in the ledger and invalidates its three-run summary. */
public final class OpenReport {
    private static final String COLUMNS = "directory,case,serverCpus,round,profiled,targetRps,seconds,warmupSeconds,"
            + "status,planned,issued,requests,responses,successes,errors,invalid,timeouts,connectionErrors,internalErrors,"
            + "sessionLimit,peakSessions,blockedNanos,pacing99Ms,pacingMaxMs,afterDeadline,drainNanos,elapsedNanos,"
            + "processNanos,totalMicros,serverPct,clientNanos,clientCpus,clientPct,serverUsageUs,clientUsageUs,"
            + "serverThrottled,clientThrottled,serverThrottledUs,clientThrottledUs,serverGuestBusyPct,clientGuestBusyPct,"
            + "serverPressureSomeUs,serverPressureFullUs,clientPressureSomeUs,clientPressureFullUs,"
            + "p50,p95,p99,samples,sampledNanos,biased,lost,failed,dataLoss,unknownSamples,coveragePct,"
            + "frameworkSamples,frameworkPct,unflaggedFrameworkPct,frameworkMicros,stackPct,stackMicros,"
            + "appMicros,quotePlatform,quoteVirtual,quoteMissing,exampleThread,threadCheck,start,end,"
            + "ramp.requests,ramp.blockedNanos,warmup.requests,warmup.blockedNanos,transport,"
            + "hyperfoil,latencyOrigin,ramp.clockMismatches,warmup.clockMismatches,clockMismatches,"
            + "latestDue,latestPrepared,wallElapsedMs,wallMinusElapsedMs,clientGcCount,clientGcPauseCount,clientGcPauseMs,clientGcPauseMaxMs,"
            + "clientSafepointCount,clientSafepointMs,clientSafepointMaxMs,clientPauseUnionMs,"
            + "clientCompilationCount,clientCompilationMs,clientCompilationWallMs,clientCompilerThreads,"
            + "clientCompilerLoadSamples,clientCompilerThreadMaxPct,clientDataLossBytes,clientUnpairedSafepoints,"
            + "clientLateGcPauseMs,clientLateSafepointMs,clientLateCompilationMs";
    private static final List<String> ALL = List.of("quarkus-indexed", "quarkus-indexed-loop",
            "spring-indexed", "spring-indexed-webflux", "quarkus-indexed-virtual", "spring-indexed-virtual",
            "quarkus-scan", "spring-scan");

    private OpenReport() {
    }

    private record Trial(String name, Properties values) {
        String get(String key) {
            return values.getProperty(key, "");
        }

        boolean accepted() {
            return get("status").equals("ok");
        }

        String csv() {
            return Arrays.stream(COLUMNS.split(",")).map(this::get).map(OpenReport::escape)
                    .collect(Collectors.joining(","));
        }
    }

    private static String escape(String text) {
        return text.contains(",") || text.contains("\"") || text.contains("\n")
                ? "\"" + text.replace("\"", "\"\"") + "\"" : text;
    }

    private static long n(Properties p, String key) {
        return Long.parseLong(p.getProperty(key, "-1"));
    }

    private static String format(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }

    private static boolean countMatches(Properties p, String prefix) {
        long issued = n(p, prefix + "issued");
        return issued > 0 && issued == n(p, prefix + "requests") && issued == n(p, prefix + "responses")
                && issued == n(p, prefix + "successes") && n(p, prefix + "invalid") == 0
                && n(p, prefix + "errors") == 0 && n(p, prefix + "timeouts") == 0
                && n(p, prefix + "connectionErrors") == 0 && n(p, prefix + "internalErrors") == 0
                && "false".equals(p.getProperty(prefix + "sessionLimit"))
                && "true".equals(p.getProperty(prefix + "correct"));
    }

    static List<String> checks(Properties p) {
        var problems = new ArrayList<String>();
        if (!"0.30.0".equals(p.getProperty("hyperfoil"))
                || !"session.scheduledStartNanoTime".equals(p.getProperty("latencyOrigin"))
                || n(p, "ramp.clockMismatches") != 0 || n(p, "warmup.clockMismatches") != 0
                || n(p, "clockMismatches") != 0) {
            problems.add("client-clock");
        }
        if (!"true".equals(p.getProperty("complete")) || !countMatches(p, "")
                || !countMatches(p, "ramp.") || !countMatches(p, "warmup.")) {
            problems.add("incomplete");
        }
        if (!"false".equals(p.getProperty("sessionLimit"))) {
            problems.add("session-limit");
        }
        if (n(p, "blockedNanos") != 0) {
            problems.add("connection-wait");
        }
        long target = n(p, "targetRps") * n(p, "seconds");
        if (target <= 0 || target != n(p, "planned") || Math.abs(n(p, "requests") - target) > 0.005 * target) {
            problems.add("arrivals");
        }
        if (!(Double.parseDouble(p.getProperty("pacing99Ms", "NaN")) < 10)) {
            problems.add("pacing");
        }
        long elapsed = n(p, "elapsedNanos");
        long window = n(p, "seconds") * 1_000_000_000L;
        if (p.containsKey("start") && p.containsKey("end") && elapsed > 0) {
            long wall = Duration.between(Instant.parse(p.getProperty("start")), Instant.parse(p.getProperty("end")))
                    .toNanos();
            p.setProperty("wallElapsedMs", format("%.6f", wall / 1e6));
            p.setProperty("wallMinusElapsedMs", format("%.6f", (wall - elapsed) / 1e6));
            if (Math.abs(wall - elapsed) > 100_000_000L) {
                problems.add("clock-step");
            }
        }
        if (elapsed <= 0 || Math.abs(elapsed - window) > 0.01 * window || n(p, "drainNanos") < 0
                || !p.containsKey("start") || !p.containsKey("end") || problems.contains("clock-step")) {
            problems.add("window");
        }
        for (String side : List.of("server", "client")) {
            if (n(p, side + "Throttled") != 0 || n(p, side + "ThrottledUs") != 0) {
                problems.add(side + "-throttle");
            }
        }
        double server = n(p, "processNanos") * 100.0 / elapsed / n(p, "serverCpus");
        double client = n(p, "clientNanos") * 100.0 / elapsed / n(p, "clientCpus");
        if (!(server > 0 && server <= 90)) {
            problems.add("server-pressure");
        }
        if (!(client > 0 && client < 70)) {
            problems.add("client-pressure");
        }
        if (elapsed > 0 && n(p, "serverCpus") > 0 && n(p, "clientCpus") > 0) {
            p.setProperty("serverPct", format("%.3f", server));
            p.setProperty("clientPct", format("%.3f", client));
        }
        if (n(p, "successes") > 0 && n(p, "processNanos") > 0) {
            p.setProperty("totalMicros", format("%.6f", n(p, "processNanos") / 1000.0 / n(p, "successes")));
        }
        return problems;
    }

    static boolean verified(Path dir, Properties p) throws IOException {
        String server = switch (p.getProperty("serverCpus", "")) {
            case "1" -> "0";
            case "2" -> "0-1";
            case "4" -> "0-3";
            default -> "";
        };
        if (server.isEmpty() || n(p, "clientCpus") != 4) {
            return false;
        }
        for (String when : List.of("before", "after")) {
            Path file = dir.resolve("cpu-" + when + ".properties");
            if (!Files.isRegularFile(file)) {
                return false;
            }
            var sample = Experiment.read(file);
            for (String side : List.of("client", "server")) {
                String mask = side.equals("server") ? server : "4-7";
                if (!mask.equals(sample.getProperty(side + ".cpuset.cpus.effective"))
                        || !mask.equals(sample.getProperty(side + ".Cpus_allowed_list"))
                        || !sample.getProperty(side + ".cpu.max", "").matches("max\\s+[0-9]+")) {
                    return false;
                }
            }
        }
        return true;
    }

    // Detect a stale or mismatched run.properties even if both CPU masks happen to match.
    static boolean countersAgree(Path dir, Properties p) throws IOException {
        var before = Experiment.read(dir.resolve("cpu-before.properties"));
        var after = Experiment.read(dir.resolve("cpu-after.properties"));
        if (!p.getProperty("start", "").equals(before.getProperty("instant"))
                || !p.getProperty("end", "").equals(after.getProperty("instant"))) {
            return false;
        }
        for (String key : List.of("serverNanos", "clientNanos", "serverUsageUs", "clientUsageUs",
                "serverThrottled", "clientThrottled", "serverThrottledUs", "clientThrottledUs", "mono")) {
            String result = switch (key) {
                case "serverNanos" -> "processNanos";
                case "mono" -> "elapsedNanos";
                default -> key;
            };
            if (!before.containsKey(key) || !after.containsKey(key) || n(p, result) < 0
                    || n(after, key) - n(before, key) != n(p, result)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesPlan(String mode, Properties p) {
        int rate = switch (mode) {
            case "check" -> 1_000;
            case "probe" -> 20_000;
            case "pressure" -> 50_000;
            default -> 10_000;
        };
        int length = switch (mode) {
            case "comparison" -> 30;
            case "profiles" -> 20;
            case "check" -> 5;
            default -> 10;
        };
        int warmup = mode.equals("comparison") ? 25 : mode.equals("check") ? 9 : 20;
        return n(p, "targetRps") == rate && n(p, "seconds") == length && n(p, "warmupSeconds") == warmup;
    }

    private static void clientRecording(Path dir, Properties p, boolean summaryOnly) throws IOException {
        var metrics = summaryOnly ? Experiment.read(dir.resolve("client-metrics.properties")) : ClientProfile.analyze(dir);
        if (!Files.isRegularFile(dir.resolve("client-events.csv"))
                || !p.getProperty("start", "").equals(metrics.getProperty("clientStart"))
                || !p.getProperty("end", "").equals(metrics.getProperty("clientEnd"))
                || n(metrics, "clientDataLossBytes") != 0 || n(metrics, "clientUnpairedSafepoints") != 0
                || n(metrics, "clientGcPauseCount") < 0 || n(metrics, "clientSafepointCount") < 0
                || n(metrics, "clientCompilationCount") < 0) {
            throw new IOException("Incomplete client telemetry or a different measurement window");
        }
        for (String key : metrics.stringPropertyNames()) {
            if (key.startsWith("client") && !p.containsKey(key)) {
                p.setProperty(key, metrics.getProperty(key));
            }
        }
    }

    private static Trial read(Path dir, String mode, boolean summaryOnly) throws IOException {
        String id = dir.getFileName().toString();
        Path file = dir.resolve("run.properties");
        var p = Files.isRegularFile(file) ? Experiment.read(file) : new Properties();
        p.setProperty("directory", id);
        var problems = checks(p);
        if (!verified(dir, p)) {
            problems.add("affinity");
        } else if (!countersAgree(dir, p)) {
            problems.add("counters");
        }
        boolean profiled = "true".equals(p.getProperty("profiled"));
        if (!id.equals(p.getProperty("round") + "-" + p.getProperty("serverCpus") + "-" + p.getProperty("case"))
                || !Boolean.toString(mode.equals("profiles")).equals(p.getProperty("profiled"))) {
            problems.add("identity");
        }
        if (!matchesPlan(mode, p)) {
            problems.add("plan");
        }
        if (p.containsKey("start") && p.containsKey("end") && !problems.contains("clock-step")) {
            try {
                clientRecording(dir, p, summaryOnly);
            } catch (IOException e) {
                IO.println(id + " client: " + e.getMessage());
                problems.add("client-telemetry");
            }
        }
        if (profiled && problems.isEmpty()) {
            try {
                Analyzer.analyze(dir);
                p.putAll(Experiment.read(dir.resolve("metrics.properties")));
                String result = Report.checkThreadType(p.getProperty("case"), p).replace("*", "");
                p.setProperty("threadCheck", result);
            } catch (IOException e) {
                IO.println(id + " recording: " + e.getMessage());
                problems.add("recording");
            }
        }
        p.setProperty("status", problems.isEmpty() ? "ok" : String.join("+", problems));
        return new Trial(id, p);
    }

    static List<String> groups() {
        var groups = new ArrayList<String>();
        for (int n : List.of(1, 2, 4)) {
            for (String name : n == 2 ? ALL : ALL.subList(0, 2)) {
                groups.add(n + "-" + name);
            }
        }
        return groups;
    }

    private static boolean summary(Path root, Map<String, Trial> trials, StringBuilder report) throws IOException {
        boolean complete = trials.size() == 3 * groups().size();
        var rows = new ArrayList<String>();
        rows.add("serverCpus,case,round1,round2,round3,accepted,medianMicros,minMicros,maxMicros");
        report.append("## Unprofiled server CPU per validated quote\n\n")
                .append("Each entry is process CPU in microseconds. A group needs all three accepted rounds for a median. ")
                .append("Only compare cases with the same CPU allocation and arrival rate.\n\n")
                .append("| vCPUs | Case | Round 1 | Round 2 | Round 3 | Median |\n|---:|---|---:|---:|---:|---:|\n");
        for (String key : groups()) {
            var group = key.split("-", 2);
            var cells = new ArrayList<>(List.of(group));
            var values = new ArrayList<Double>();
            for (int i = 1; i <= 3; i++) {
                var trial = trials.get(i + "-" + key);
                if (trial != null && trial.accepted()) {
                    values.add(Double.valueOf(trial.get("totalMicros")));
                    cells.add(trial.get("totalMicros"));
                } else {
                    cells.add(trial == null ? "missing" : "flagged");
                    complete = false;
                }
            }
            String median = "";
            String range = ",,";
            if (values.size() == 3) {
                values.sort(null);
                median = values.get(1).toString();
                range = median + "," + values.getFirst() + "," + values.getLast();
            }
            rows.add(String.join(",", cells) + "," + values.size() + "," + range);
            cells.add(median);
            report.append("| ").append(String.join(" | ", cells)).append(" |\n");
        }
        Files.write(root.resolve("summary.csv"), rows);
        return complete;
    }

    public static void main(String[] args) throws IOException {
        Path root = Path.of(args[0]);
        var environment = Experiment.read(root.resolve("environment.txt"));
        String mode = environment.getProperty("mode");
        boolean summaryOnly = "summary".equals(environment.getProperty("clientTelemetry"));
        if (mode == null || !List.of("check", "comparison", "probe", "pressure", "profiles").contains(mode)) {
            throw new IllegalArgumentException("Expected an open-model suite directory");
        }
        var trials = new TreeMap<String, Trial>();
        var csv = new ArrayList<String>();
        csv.add(COLUMNS);
        try (var dirs = Files.list(root.resolve("runs"))) {
            for (var dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                Trial trial;
                try {
                    trial = read(dir, mode, summaryOnly);
                } catch (IOException | IllegalArgumentException | java.time.DateTimeException e) {
                    String id = dir.getFileName().toString();
                    IO.println(id + " unreadable: " + e.getMessage());
                    var values = new Properties();
                    values.setProperty("directory", id);
                    values.setProperty("status", "unreadable");
                    trial = new Trial(id, values);
                }
                trials.put(trial.name(), trial);
                csv.add(trial.csv());
            }
        }
        var report = new StringBuilder("# Hyperfoil ").append(mode).append("\n\n");
        report.append("See [individual measurements](runs.csv). The server and client have disjoint guest CPU sets. ")
                .append("The physical host is shared. Response percentiles include generator delays from the scheduled ")
                .append("session start. Keep them out of server rankings.\n\n");
        if (summaryOnly) {
            report.append("This archive uses saved client metrics and event timelines. Raw recordings are omitted.\n\n");
        }
        boolean ok = !trials.isEmpty() && trials.values().stream().allMatch(Trial::accepted);
        if (mode.equals("comparison")) {
            ok &= summary(root, trials, report);
        } else if (mode.equals("profiles")) {
            ok &= trials.size() == ALL.size();
            report.append("## JFR diagnostics\n\nOne short recording per case. Use these samples to inspect execution, ")
                    .append("not as extra repetitions of the unprofiled comparison. The thread check distinguishes ")
                    .append("platform and virtual threads. Inspect the example name and stack for dispatch.\n\n")
                    .append("| Case | Samples | Lost | Biased | Coverage % | Direct % | Direct µs | Thread type | Example |\n")
                    .append("|---|---:|---:|---:|---:|---:|---:|---|---|\n");
            for (String name : ALL) {
                var t = trials.get("1-2-" + name);
                if (t == null || !t.accepted()) {
                    ok = false;
                    continue;
                }
                report.append(format("| %s | %s | %s | %s | %s | %s | %s | %s | %s |\n",
                        name, t.get("samples"), t.get("lost"), t.get("biased"), t.get("coveragePct"),
                        t.get("frameworkPct"), t.get("frameworkMicros"), t.get("threadCheck"), t.get("exampleThread")));
            }
        } else {
            var pair = mode.equals("check") ? List.of("1-2-quarkus-indexed", "1-2-spring-indexed")
                    : List.of("1-1-quarkus-indexed", "1-4-quarkus-indexed-loop");
            ok &= trials.size() == pair.size() && trials.keySet().containsAll(pair);
            report.append(mode.equals("check") ? "Short smoke check only.\n" : "Pressure check only. No capacity estimate.\n");
        }
        report.append("\n## Delivery and CPU diagnostics\n\nPercentages are JVM CPU divided by elapsed time and the ")
                .append("number of allowed vCPUs. Wait is aggregate connection wait. Pacing compares request body ")
                .append("preparation with each session's scheduled start. A clock-step flag means wall time and ")
                .append("monotonic elapsed time disagree by more than 100 ms. Timeline analysis is skipped for ")
                .append("such a trial. See runs.csv for raw counters.\n\n")
                .append("| Trial | Status | Plan | Requests | Verified | Peak sessions | Wait ns | Pacing p99 ms | Server % | Client % | Throttles (server/client) |\n")
                .append("|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|\n");
        for (var t : trials.values()) {
            report.append(format("| %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s/%s |\n",
                    t.name(), t.get("status"), t.get("planned"), t.get("requests"), t.get("successes"),
                    t.get("peakSessions"), t.get("blockedNanos"), t.get("pacing99Ms"), t.get("serverPct"),
                    t.get("clientPct"), t.get("serverThrottled"), t.get("clientThrottled")));
        }
        report.append("\n## Load generator JFR\n\nEach row covers the CPU measurement window. Safepoints include ")
                .append("the time to reach them and can contain GC pauses. The last three columns count only the ")
                .append("overlap with the longest delay between a session deadline and body preparation. Compilation ")
                .append("can run concurrently with client work. Overlap alone cannot explain a delay.\n\n")
                .append("| Trial | GC pauses ms | Safepoints ms | Compilations | Max delay ms | GC overlap ms | Safepoint overlap ms | Compiler overlap ms |\n")
                .append("|---|---:|---:|---:|---:|---:|---:|---:|\n");
        for (var t : trials.values()) {
            report.append(format("| %s | %s | %s | %s | %s | %s | %s | %s |\n",
                    t.name(), t.get("clientGcPauseMs"), t.get("clientSafepointMs"), t.get("clientCompilationCount"),
                    t.get("pacingMaxMs"), t.get("clientLateGcPauseMs"), t.get("clientLateSafepointMs"),
                    t.get("clientLateCompilationMs")));
        }
        if (!ok) {
            report.insert(report.indexOf("\n\n") + 2, "**Incomplete or flagged suite. Inspect the individual trials.**\n\n");
        }
        Files.write(root.resolve("runs.csv"), csv);
        Files.writeString(root.resolve("report.md"), report);
        IO.println("Wrote " + trials.size() + " trials to " + root);
        if (!ok) {
            throw new IOException("Incomplete or flagged suite. See " + root.resolve("report.md"));
        }
    }
}
