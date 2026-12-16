package com.themainthread.measure;

import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedStackTrace;
import jdk.jfr.consumer.RecordingFile;

final class Analyzer {
    enum Category {
        FRAMEWORK, GENERATED, HTTP, JSON, CORE, ADAPTER, JDK, NATIVE, OTHER, UNKNOWN
    }

    record Leaf(Category category, String method) {}

    private record Total(long samples, long nanos) {
        Total plus(Total other) {
            return new Total(samples + other.samples, nanos + other.nanos);
        }
    }

    private final Map<Category, Total> categories = new EnumMap<>(Category.class);
    private final Map<Leaf, Total> methods = new HashMap<>();
    private Total all = new Total(0, 0);
    private long failed, biased, lost, dataLoss;
    private long quotePlatform, quoteVirtual, quoteMissing;
    private String exampleThread = "";
    private final Map<Category, Total> flagged = new EnumMap<>(Category.class);

    private Analyzer() {
        for (var category : Category.values()) {
            categories.put(category, new Total(0, 0));
            flagged.put(category, new Total(0, 0));
        }
    }

    static void analyze(Path run) throws IOException {
        var properties = new Properties();
        try (var input = Files.newInputStream(run.resolve("run.properties"))) {
            properties.load(input);
        }
        var start = Instant.parse(properties.getProperty("start"));
        var end = Instant.parse(properties.getProperty("end"));
        long successes = Long.parseLong(properties.getProperty("successes"));
        long processNanos = Long.parseLong(properties.getProperty("processNanos"));
        if (!start.isBefore(end) || successes <= 0 || processNanos <= 0) {
            throw new IOException("Expected a positive window, successful requests and server CPU time in " + run);
        }

        var analyzer = new Analyzer();
        switch (properties.getProperty("profiled", "")) {
            case "true" -> analyzer.read(run.resolve("recording.jfr"), start, end);
            case "false" -> { }
            default -> throw new IOException("Missing or invalid profiled flag in " + run);
        }
        analyzer.write(run, successes, processNanos);
    }

    private void read(Path path, Instant start, Instant end) throws IOException {
        try (var file = new RecordingFile(path)) {
            while (file.hasMoreEvents()) {
                var event = file.readEvent();
                var time = event.getStartTime();
                if (time.isBefore(start) || !time.isBefore(end)) {
                    continue;
                }
                switch (event.getEventType().getName()) {
                    case "jdk.CPUTimeSample" -> sample(event);
                    case "jdk.CPUTimeSamplesLost" -> lost += event.getInt("lostSamples");
                    case "jdk.DataLoss" -> dataLoss += event.getLong("amount");
                }
            }
        }
        if (all.samples == categories.get(Category.UNKNOWN).samples) {
            throw new IOException("No usable jdk.CPUTimeSample events in the measurement window of " + path);
        }
    }

    private void sample(RecordedEvent event) throws IOException {
        // A delayed signal can account for more than one configured sampling period.
        long nanos = event.getDuration("samplingPeriod").toNanos();
        if (nanos <= 0) {
            throw new IOException("Invalid CPU sampling period " + nanos);
        }
        Leaf leaf;
        if (event.getBoolean("failed")) {
            failed++;
            leaf = new Leaf(Category.UNKNOWN, "[failed stack walk]");
        } else {
            leaf = leaf(event.getStackTrace());
            inspectQuoteThread(event);
        }
        var weight = new Total(1, nanos);
        if (event.getBoolean("biased")) {
            biased++;
            flagged.merge(leaf.category, weight, Total::plus);
        }
        all = all.plus(weight);
        categories.merge(leaf.category, weight, Total::plus);
        methods.merge(leaf, weight, Total::plus);
    }

    // This checks execution context only. A matching stack still contributes just one CPU leaf.
    private void inspectQuoteThread(RecordedEvent event) {
        var trace = event.getStackTrace();
        if (trace == null) {
            return;
        }
        for (var frame : trace.getFrames()) {
            var method = frame.getMethod();
            if (method == null || !method.getName().equals("quote")) {
                continue;
            }
            String owner = method.getType().getName();
            if (!owner.equals("com.themainthread.quote.Pricing")
                    && !owner.equals("com.themainthread.quarkus.QuoteResource")
                    && !owner.equals("com.themainthread.spring.QuoteController")) {
                continue;
            }
            var thread = event.getThread();
            if (thread == null) {
                quoteMissing++;
            } else {
                if (thread.isVirtual()) {
                    quoteVirtual++;
                } else {
                    quotePlatform++;
                }
                if (exampleThread.isEmpty() && thread.getJavaName() != null) {
                    exampleThread = thread.getJavaName();
                }
            }
            return;
        }
    }

    // Attribute each sample exactly once, even if a dispatcher occurs deeper in the stack.
    private static Leaf leaf(RecordedStackTrace trace) {
        if (trace == null || trace.getFrames().isEmpty()) {
            return new Leaf(Category.UNKNOWN, "[no stack]");
        }
        var frame = trace.getFrames().getFirst();
        var method = frame.getMethod();
        if (method == null) {
            return new Leaf(Category.UNKNOWN, "[no method]");
        }
        String owner = method.getType().getName();
        var category = !frame.isJavaFrame() || Modifier.isNative(method.getModifiers())
                ? Category.NATIVE : category(owner);
        return new Leaf(category, owner + "." + method.getName() + method.getDescriptor());
    }

    static Category category(String owner) {
        // Generated serializers, handlers and proxies can live in the application's package.
        if (owner.startsWith("com.fasterxml.jackson.") || owner.startsWith("tools.jackson.")
                || owner.contains("$quarkusjacksonserializer") || owner.contains("$quarkusjacksondeserializer")) {
            return Category.JSON;
        }
        if (owner.contains("$quarkusrestinvoker$") || owner.contains("$resteasyreactiveinvoker$")
                || (owner.startsWith("io.quarkus.") && owner.endsWith("$Generated"))
                || owner.endsWith("_ClientProxy") || owner.endsWith("_Subclass") || owner.endsWith("_Bean")
                || owner.contains("$$SpringCGLIB$$") || owner.contains("$$EnhancerBySpringCGLIB$$")
                || (owner.startsWith("jdk.proxy") && owner.contains(".$Proxy"))) {
            return Category.GENERATED;
        }
        if (owner.startsWith("io.quarkus.") || owner.startsWith("org.jboss.resteasy.reactive.")
                || owner.startsWith("org.springframework.")) {
            return Category.FRAMEWORK;
        }
        if (owner.startsWith("io.vertx.") || owner.startsWith("io.netty.") || owner.startsWith("reactor.netty.")
                || owner.startsWith("org.apache.tomcat.") || owner.startsWith("org.apache.catalina.")
                || owner.startsWith("org.apache.coyote.")) {
            return Category.HTTP;
        }
        if (owner.startsWith("com.themainthread.quote.")) {
            return Category.CORE;
        }
        if (owner.startsWith("com.themainthread.")) {
            return Category.ADAPTER;
        }
        if (owner.startsWith("java.") || owner.startsWith("javax.") || owner.startsWith("jdk.")
                || owner.startsWith("sun.") || owner.startsWith("com.sun.")) {
            return Category.JDK;
        }
        return Category.OTHER;
    }

    private void write(Path run, long successes, long processNanos) throws IOException {
        var metrics = new Properties();
        var direct = categories.get(Category.FRAMEWORK);
        var stack = direct.plus(categories.get(Category.GENERATED)).plus(categories.get(Category.HTTP));
        var app = categories.get(Category.CORE).plus(categories.get(Category.ADAPTER));
        metrics.setProperty("samples", Long.toString(all.samples));
        metrics.setProperty("sampledNanos", Long.toString(all.nanos));
        metrics.setProperty("coveragePct", number(100.0 * all.nanos / processNanos));
        metrics.setProperty("failed", Long.toString(failed));
        metrics.setProperty("biased", Long.toString(biased));
        long unflaggedNanos = all.nanos - flagged.values().stream().mapToLong(Total::nanos).sum();
        long unflaggedFrameworkNanos = direct.nanos - flagged.get(Category.FRAMEWORK).nanos;
        metrics.setProperty("unflaggedNanos", Long.toString(unflaggedNanos));
        metrics.setProperty("unflaggedFrameworkPct", unflaggedNanos == 0 ? ""
                : number(100.0 * unflaggedFrameworkNanos / unflaggedNanos));
        metrics.setProperty("lost", Long.toString(lost));
        metrics.setProperty("dataLoss", Long.toString(dataLoss));
        metrics.setProperty("unknownSamples", Long.toString(categories.get(Category.UNKNOWN).samples));
        metrics.setProperty("quotePlatform", Long.toString(quotePlatform));
        metrics.setProperty("quoteVirtual", Long.toString(quoteVirtual));
        metrics.setProperty("quoteMissing", Long.toString(quoteMissing));
        metrics.setProperty("exampleThread", exampleThread);
        for (var entry : Map.of("framework", direct, "stack", stack, "app", app).entrySet()) {
            var total = entry.getValue();
            metrics.setProperty(entry.getKey() + "Samples", Long.toString(total.samples));
            metrics.setProperty(entry.getKey() + "Pct", percentage(total));
            metrics.setProperty(entry.getKey() + "Micros", number(total.nanos / 1_000.0 / successes));
        }
        if (all.samples == 0) {
            metrics.replaceAll((key, value) -> "");
        }
        metrics.setProperty("totalMicros", number(processNanos / 1_000.0 / successes));
        try (var output = Files.newOutputStream(run.resolve("metrics.properties"))) {
            metrics.store(output, "CPU per successful request, dataLoss in bytes");
        }

        String header = "category,samples,nanos,pct,microsPerRequest";
        try (var summary = Files.newBufferedWriter(run.resolve("categories.csv"));
                var details = Files.newBufferedWriter(run.resolve("methods.csv"))) {
            summary.write(header + ",biasedSamples,biasedNanos\n");
            details.write(header + ",method\n");
            if (all.samples > 0) {
                for (var category : Category.values()) {
                    var marked = flagged.get(category);
                    summary.write(row(category, categories.get(category), successes) + "," + marked.samples
                            + "," + marked.nanos + "\n");
                }
            }
            var order = Comparator.<Leaf>comparingLong(key -> methods.get(key).nanos).reversed()
                    .thenComparing(Leaf::method);
            for (var leaf : methods.keySet().stream().sorted(order).toList()) {
                details.write(row(leaf.category, methods.get(leaf), successes) + ",\""
                        + leaf.method.replace("\"", "\"\"") + "\"\n");
            }
        }
    }

    private String row(Category category, Total total, long successes) {
        return category + "," + total.samples + "," + total.nanos + "," + percentage(total)
                + "," + number(total.nanos / 1_000.0 / successes);
    }

    private String percentage(Total total) {
        return all.nanos == 0 ? "" : number(100.0 * total.nanos / all.nanos);
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.6f", value);
    }
}
