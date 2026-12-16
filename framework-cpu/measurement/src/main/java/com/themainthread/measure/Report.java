package com.themainthread.measure;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.themainthread.measure.Analyzer.Category;
import com.themainthread.measure.Analyzer.Leaf;

final class Report {
    private static final String COLUMNS = "case,round,profiled,targetRps,successes,rps,p50,p95,p99,lag99,"
            + "frameworkPct,frameworkMicros,stackPct,stackMicros,totalMicros,appPct,appMicros,"
            + "samples,frameworkSamples,failed,biased,lost,dataLoss,unknownSamples,coveragePct,unflaggedFrameworkPct";

    private Report() {
    }

    record Run(Path directory, Properties data) {
        String name() {
            return data.getProperty("case");
        }

        int round() {
            return Integer.parseInt(data.getProperty("round"));
        }

        boolean profiled() {
            return Boolean.parseBoolean(data.getProperty("profiled"));
        }

        double value(String key) {
            return Double.parseDouble(data.getProperty(key));
        }

        String label() {
            return name() + " · " + round();
        }
    }

    static void generate(Path output) throws IOException {
        var rows = new ArrayList<Run>();
        try (var dirs = Files.list(output.resolve("runs"))) {
            for (var dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                Analyzer.analyze(dir);
                var row = Experiment.read(dir.resolve("run.properties"));
                row.putAll(Experiment.read(dir.resolve("metrics.properties")));
                rows.add(new Run(dir, row));
            }
        }
        if (rows.isEmpty()) {
            throw new IOException("No run directories");
        }
        write(output, rows);
        IO.println("Wrote " + rows.size() + " rows to runs.csv and summarized them in report.md");
    }

    static void write(Path output, List<Run> rows) throws IOException {
        var csv = new ArrayList<String>();
        csv.add(COLUMNS);
        for (var row : rows) {
            csv.add(Arrays.stream(COLUMNS.split(",")).map(row.data::getProperty).collect(Collectors.joining(",")));
        }
        var profiles = rows.stream().filter(Run::profiled).toList();
        var cases = profiles.stream().collect(Collectors.groupingBy(Run::name, TreeMap::new, Collectors.toList()));
        var controls = rows.stream().filter(run -> !run.profiled()).toList();
        var report = new StringBuilder("# Parcel quote CPU measurements\n\n");
        var environment = Experiment.read(output.resolve("environment.txt"));
        if ("smoke".equals(environment.getProperty("mode"))) {
            report.append("**Smoke test only.** These short runs check the harness and cannot support performance comparisons.\n\n");
        } else if ("reactive".equals(environment.getProperty("mode"))) {
            report.append("**Spring web stacks.** Compare indexed Spring MVC on Tomcat and WebFlux on Reactor Netty ")
                    .append("with Quarkus on the event loop as a reference. Both Spring's server and web stack change. ")
                    .append("Each JVM warms up for 20 seconds and measures 30 seconds with profiling on. ")
                    .append("Use process CPU and client latency as outcomes. There is no minimum sample count.\n\n");
            if (cases.size() != 3 || cases.values().stream().anyMatch(group -> group.size() != 3)) {
                report.append("**Partial experiment.** Expect three profiled runs per case.\n\n");
            }
        } else if ("virtual".equals(environment.getProperty("mode"))) {
            report.append("**Virtual threads.** All four servers use the index. Compare each framework's virtual ")
                    .append("threads with its own default at the same rate. Each JVM warms up for 20 seconds and ")
                    .append("runs for 30 seconds with profiling on. Use process CPU and client latency as outcomes. ")
                    .append("The short profiles have no minimum sample count.\n\n");
            if (cases.size() != 4 || cases.values().stream().anyMatch(group -> group.size() != 4)) {
                report.append("**Partial experiment.** Expect four profiled runs per case.\n\n");
            }
        } else if ("dispatch".equals(environment.getProperty("mode"))) {
            report.append("**Indexed dispatch comparison.** The three cases are the original Quarkus worker, ")
                    .append("Quarkus with `@NonBlocking` (loop) and Spring MVC. Each window follows 30 seconds ")
                    .append("of warmup and measures 40 seconds with profiling on. Compare process CPU and p95 within rounds. ")
                    .append("These shorter runs have no minimum sample count. Use the profiles to inspect stacks.\n\n");
            if (cases.size() != 3 || cases.values().stream().anyMatch(group -> group.size() != 3)) {
                report.append("**Partial experiment.** Expect three profiled runs per case.\n\n");
            }
        } else if (cases.size() != 4 || cases.values().stream().anyMatch(group -> group.size() != 5)
                || controls.size() != 4) {
            report.append("**Partial experiment.** Only the completed runs and matched pairs appear below.\n\n");
        }
        report.append("Each row in [runs.csv](runs.csv) represents one fresh server JVM. See the ")
                .append("[runtime settings](environment.txt) and [individual recordings and tables](runs/). ")
                .append("The differences describe this workload and host. They cannot establish a general ranking or a cause.\n\n");
        if (!profiles.isEmpty()) {
            if (List.of("virtual", "reactive").contains(environment.getProperty("mode", ""))) {
                quoteThreads(report, profiles);
            }
            summaries(report, cases);
            differences(report, cases);
            diagnostics(report, profiles);
        }
        rawRuns(report, rows);
        controls(report, controls, cases);
        if (!cases.isEmpty()) {
            report.append("\n## Leaf methods\n\nEach table lists five methods with the largest combined sampling periods ")
                    .append("across profiled runs. Bold marks the leading direct framework method, with an extra row ")
                    .append("when it falls outside the five. Each run’s `methods.csv` includes full signatures.\n");
            for (var entry : cases.entrySet()) {
                methods(report, entry.getKey(), entry.getValue());
            }
        }
        Files.write(output.resolve("runs.csv"), csv);
        Files.writeString(output.resolve("report.md"), report);
    }

    private static void quoteThreads(StringBuilder out, List<Run> runs) throws IOException {
        out.append("## Which thread ran the quote?\n\n")
                .append("These counts include each in-window CPU sample with Pricing.quote, QuoteResource.quote or ")
                .append("QuoteController.quote on the stack once. The JFR thread's isVirtual() flag determines ")
                .append("the column. The check distinguishes platform and virtual threads only. ")
                .append("Inspect names and stacks to distinguish workers from event loops. ")
                .append("Counts describe samples. All threads contribute to the CPU estimates.\n\n");
        table(out, "Case · round | Platform | Virtual | Missing thread | Example thread | Thread type");
        for (Run run : runs) {
            out.append(format("| %s | %s | %s | %s | %s | %s |\n", run.label(),
                    run.data.getProperty("quotePlatform"), run.data.getProperty("quoteVirtual"),
                    run.data.getProperty("quoteMissing"), run.data.getProperty("exampleThread"),
                    checkThreadType(run.name(), run.data)));
        }
        out.append('\n');
    }

    static String checkThreadType(String name, Properties metrics) throws IOException {
        long platform = Long.parseLong(metrics.getProperty("quotePlatform"));
        long virtual = Long.parseLong(metrics.getProperty("quoteVirtual"));
        if ((name.endsWith("-virtual") ? platform : virtual) != 0) {
            throw new IOException("Unexpected thread type in " + name
                    + ". Check the build-time Quarkus property and the Spring Boot launch flag.");
        }
        return platform + virtual == 0 ? "**Inconclusive**" : "Matched";
    }

    record Stats(double median, double min, double max) {
        static Stats of(double... input) {
            var sorted = input.clone();
            Arrays.sort(sorted);
            int n = sorted.length;
            if (n == 0) {
                throw new IllegalArgumentException("Need at least one observation");
            }
            return new Stats((sorted[(n - 1) / 2] + sorted[n / 2]) / 2, sorted[0], sorted[n - 1]);
        }

        String display() {
            return min == max ? format("%.3f", median) : format("%.3f [%.3f, %.3f]", median, min, max);
        }
    }

    private static Stats stats(List<Run> runs, String key) {
        return Stats.of(runs.stream().mapToDouble(run -> run.value(key)).toArray());
    }

    private static void summaries(StringBuilder out, Map<String, List<Run>> cases) {
        out.append("## Profiled runs\n\nEach cell shows the median and, where values vary, [minimum, maximum] across JVM runs. ")
                .append("CPU values are microseconds per successful quote. Process CPU comes from the OS. ")
                .append("The other CPU estimates sum the recorded sampling periods of the executing methods. ")
                .append("Shares use all sampled CPU, including unknowns.\n\n")
                .append("Framework covers direct Quarkus, RESTEasy Reactive and Spring methods. ")
                .append("Stack includes framework, generated handlers and proxies, and HTTP servers. ")
                .append("Application includes pricing and HTTP adapters. Jackson stays separate.\n\n");
        table(out, "Metric | " + cases.entrySet().stream()
                .map(e -> e.getKey() + " (n=" + e.getValue().size() + ")").collect(Collectors.joining(" | ")));
        record Metric(String title, String key) {}
        for (var metric : List.of(new Metric("Framework %", "frameworkPct"), new Metric("Framework µs", "frameworkMicros"),
                new Metric("Stack %", "stackPct"), new Metric("Stack µs", "stackMicros"),
                new Metric("Application %", "appPct"), new Metric("Application µs", "appMicros"),
                new Metric("Process µs", "totalMicros"), new Metric("Quotes/s", "rps"),
                new Metric("p50 ms", "p50"), new Metric("p95 ms", "p95"), new Metric("p99 ms", "p99"),
                new Metric("p99 launch lag ms", "lag99"), new Metric("Coverage %", "coveragePct"))) {
            out.append("| ").append(metric.title);
            for (var runs : cases.values()) {
                out.append(" | ").append(stats(runs, metric.key).display());
            }
            out.append(" |\n");
        }
    }

    record Pair(Run left, Run right) {
        double delta(String key) {
            return left.value(key) - right.value(key);
        }
    }

    static List<Pair> pairs(List<Run> left, List<Run> right) {
        var byRound = right.stream().collect(Collectors.toMap(Run::round, Function.identity()));
        var matches = new ArrayList<Pair>();
        for (var run : left) {
            var other = byRound.get(run.round());
            if (other != null && run.value("targetRps") == other.value("targetRps")
                    && run.value("seconds") == other.value("seconds")) {
                matches.add(new Pair(run, other));
            }
        }
        return matches;
    }

    private static void differences(StringBuilder out, Map<String, List<Run>> cases) {
        out.append("\n## Paired differences\n\nSubtract the second case from the first within each profiled round ")
                .append("at the same target rate and duration. Shares differ in percentage points (pp). ")
                .append("The summary gives the median [minimum, maximum] of the individual differences.\n\n");
        table(out, "First − second | Round | Framework pp | Framework µs | Stack pp | Stack µs | Process µs | p95 ms");
        for (var names : List.of(List.of("quarkus-scan", "spring-scan"), List.of("quarkus-indexed", "spring-indexed"),
                List.of("quarkus-indexed", "quarkus-scan"), List.of("spring-indexed", "spring-scan"),
                List.of("quarkus-indexed-loop", "quarkus-indexed"), List.of("quarkus-indexed-loop", "spring-indexed"),
                List.of("quarkus-indexed-virtual", "quarkus-indexed"), List.of("spring-indexed-virtual", "spring-indexed"),
                List.of("quarkus-indexed-virtual", "spring-indexed-virtual"),
                List.of("spring-indexed-webflux", "spring-indexed"),
                List.of("quarkus-indexed-loop", "spring-indexed-webflux"))) {
            var matched = pairs(cases.getOrDefault(names.getFirst(), List.of()), cases.getOrDefault(names.getLast(), List.of()));
            if (matched.isEmpty()) {
                continue;
            }
            var keys = List.of("frameworkPct", "frameworkMicros", "stackPct", "stackMicros", "totalMicros", "p95");
            String label = String.join(" − ", names);
            for (var pair : matched) {
                out.append("| ").append(label).append(" | ").append(pair.left.round());
                for (String key : keys) {
                    out.append(format(" | %+.3f", pair.delta(key)));
                }
                out.append(" |\n");
            }
            if (matched.size() == 1) {
                continue;
            }
            out.append("| ").append(label).append(" | **Summary**");
            for (String key : keys) {
                out.append(" | ").append(Stats.of(matched.stream().mapToDouble(p -> p.delta(key)).toArray()).display());
            }
            out.append(" |\n");
        }
    }

    private static void diagnostics(StringBuilder out, List<Run> profiles) {
        out.append("\n## CPU per successful quote\n\nThe stack columns already include the framework values.\n\n");
        table(out, "Case · round | Framework % | Framework µs | Stack % | Stack µs | Application % | Application µs | Process µs");
        for (var run : profiles) {
            out.append(format("| %s | %.3f | %.3f | %.3f | %.3f | %.3f | %.3f | %.3f |\n", run.label(),
                    run.value("frameworkPct"), run.value("frameworkMicros"), run.value("stackPct"), run.value("stackMicros"),
                    run.value("appPct"), run.value("appMicros"), run.value("totalMicros")));
        }
        out.append("\n## Sampling diagnostics\n\nCoverage divides sampled CPU time by process CPU time. ")
                .append("A Java thread profile can miss JVM work. Biased samples remain in the estimate. ")
                .append("Failed walks count as unknown. Lost samples have no assigned weight. ")
                .append("Small framework counts, high bias, losses or low coverage limit interpretation.\n\n");
        out.append("The last two columns compare framework share with and without events marked biased. ")
                .append("Removing them selects a different population and is only a sensitivity check.\n\n");
        table(out, "Case · round | Samples | Framework | Biased | Failed | Unknown | Lost | Data loss (bytes) | Sampled CPU s | Coverage % | Direct % | Unflagged direct %");
        for (var run : profiles) {
            out.append("| ").append(run.label());
            for (String key : List.of("samples", "frameworkSamples", "biased", "failed", "unknownSamples", "lost", "dataLoss")) {
                out.append(" | ").append(run.data.getProperty(key));
            }
            out.append(format(" | %.3f | %.2f | %.2f | %s |\n", run.value("sampledNanos") / 1e9,
                    run.value("coveragePct"), run.value("frameworkPct"), run.data.getProperty("unflaggedFrameworkPct")));
        }
    }

    private static void rawRuns(StringBuilder out, List<Run> rows) {
        out.append("\n## Load and process CPU\n\nLatency runs from scheduled arrival to response. ")
                .append("Launch lag measures the delay before the client submits the request. Both use milliseconds.\n\n");
        table(out, "Case · round | JFR | Warmup s | Load s | Target/s | Quotes | Quotes/s | Process s | Process µs/quote | p50 | p95 | p99 | Lag p99");
        for (var run : rows) {
            out.append(format("| %s | %s | %.0f | %.0f | %.0f | %.0f | %.2f | %.3f | %.3f | %.3f | %.3f | %.3f | %.3f |\n",
                    run.label(), run.profiled() ? "on" : "off", run.value("warmupSeconds"), run.value("seconds"),
                    run.value("targetRps"), run.value("successes"), run.value("rps"), run.value("processNanos") / 1e9,
                    run.value("totalMicros"), run.value("p50"), run.value("p95"), run.value("p99"), run.value("lag99")));
        }
    }

    private static void controls(StringBuilder out, List<Run> controls, Map<String, List<Run>> cases) {
        out.append("\n## Runs without profiling\n\n");
        if (controls.isEmpty()) {
            out.append("No unprofiled runs were recorded.\n");
            return;
        }
        out.append("Each difference subtracts one unprofiled run from the profiled median. ")
                .append("Ordinary run variation and run order also affect this comparison.\n\n");
        table(out, "Case · round | Profiled µs/quote | Unprofiled µs/quote | Difference µs | Profiled p95 ms | Unprofiled p95 ms | Difference ms");
        for (var run : controls) {
            var group = cases.get(run.name());
            if (group != null) {
                double cpu = stats(group, "totalMicros").median;
                double latency = stats(group, "p95").median;
                out.append(format("| %s | %.3f | %.3f | %+.3f | %.3f | %.3f | %+.3f |\n", run.label(),
                        cpu, run.value("totalMicros"), cpu - run.value("totalMicros"),
                        latency, run.value("p95"), latency - run.value("p95")));
            }
        }
    }

    private static void methods(StringBuilder out, String name, List<Run> profiles) throws IOException {
        var weights = new HashMap<Leaf, Long>();
        long sampled = 0;
        for (var run : profiles) {
            sampled += Long.parseLong(run.data.getProperty("sampledNanos"));
            var lines = Files.readAllLines(run.directory.resolve("methods.csv"));
            for (int i = 1; i < lines.size(); i++) {
                // Analyzer quotes the last field only. Keep the descriptor when grouping overloaded methods.
                String[] fields = lines.get(i).split(",", 6);
                var category = Category.valueOf(fields[0]);
                if (category != Category.UNKNOWN) {
                    String method = fields[5].substring(1, fields[5].length() - 1).replace("\"\"", "\"");
                    weights.merge(new Leaf(category, method), Long.parseLong(fields[2]), Long::sum);
                }
            }
        }
        var order = Comparator.<Leaf>comparingLong(weights::get).reversed().thenComparing(Leaf::method);
        var ranked = weights.keySet().stream().sorted(order).toList();
        var direct = ranked.stream().filter(leaf -> leaf.category() == Category.FRAMEWORK).findFirst();
        var shown = new ArrayList<>(ranked.stream().limit(5).toList());
        direct.filter(leaf -> !shown.contains(leaf)).ifPresent(shown::add);
        out.append("\n### ").append(name).append("\n\n");
        table(out, "Category | Method | Sampled CPU s | Sampled CPU %");
        for (var leaf : shown) {
            long nanos = weights.get(leaf);
            String label = direct.filter(leaf::equals).isPresent() ? "**FRAMEWORK**" : leaf.category().name();
            String method = leaf.method().split("\\(", 2)[0].replace("|", "\\|");
            out.append(format("| %s | `%s` | %.3f | %.2f |\n", label, method, nanos / 1e9, 100.0 * nanos / sampled));
        }
        if (direct.isEmpty()) {
            out.append("\nNo direct framework leaf was observed in this case.\n");
        }
    }

    private static void table(StringBuilder out, String headings) {
        out.append("| ").append(headings).append(" |\n")
                .append("|---".repeat(headings.split("\\|").length)).append("|\n");
    }

    private static String format(String pattern, Object... args) {
        return String.format(Locale.ROOT, pattern, args);
    }
}
