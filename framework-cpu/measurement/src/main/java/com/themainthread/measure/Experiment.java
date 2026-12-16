package com.themainthread.measure;

import java.io.IOException;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;

public final class Experiment {
    private static final List<String> CASES = List.of("quarkus-scan", "spring-scan", "quarkus-indexed", "spring-indexed");
    private static final List<String> DISPATCH = List.of("quarkus-indexed", "quarkus-indexed-loop", "spring-indexed");
    private static final List<String> THREADS = List.of("quarkus-indexed-virtual", "spring-indexed-virtual",
            "quarkus-indexed", "spring-indexed");
    private static final List<String> REACTIVE = List.of("spring-indexed-webflux", "quarkus-indexed-loop", "spring-indexed");
    private static final String QUARKUS = "quarkus-app/target/quarkus-app/quarkus-run.jar";
    private static final String EVENT_LOOP = "target/event-loop/" + QUARKUS;
    private static final String VIRTUAL = "target/virtual/" + QUARKUS;
    private static final String SPRING = "spring-app/target/spring-app-1.0.0-SNAPSHOT.jar";
    private static final String WEBFLUX = "target/webflux/" + SPRING;
    private static final List<String> SERVER = List.of("java", "-Xms512m", "-Xmx512m", "-XX:+UseG1GC",
            "-XX:ActiveProcessorCount=2");

    private Experiment() {
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        Path output = Path.of(args[1]);
        if (args[0].equals("analyze")) {
            Report.generate(output);
            return;
        }
        var plan = switch (args[0]) {
            case "smoke" -> new Plan(CASES, 1000, 3, 5, 1, false);
            case "benchmark" -> new Plan(CASES, calibrate(output), 60, 120, 5, true);
            case "dispatch" -> {
                var comparison = Plan.dispatch(Integer.parseInt(args[2]));
                checkResource(Path.of(QUARKUS), false);
                checkResource(Path.of(EVENT_LOOP), true);
                yield comparison;
            }
            case "virtual" -> {
                var comparison = Plan.virtual(Integer.parseInt(args[2]));
                checkResource(Path.of(QUARKUS), false);
                checkResource(Path.of(VIRTUAL), false);
                checkSpring(Path.of(SPRING), false);
                yield comparison;
            }
            case "reactive" -> {
                var comparison = Plan.reactive(Integer.parseInt(args[2]));
                checkResource(Path.of(EVENT_LOOP), true);
                checkSpring(Path.of(SPRING), false);
                checkSpring(Path.of(WEBFLUX), true);
                yield comparison;
            }
            default -> throw new IllegalArgumentException("Unknown experiment " + args[0]);
        };
        Path runs = Files.createDirectory(output.resolve("runs"));
        Files.writeString(output.resolve("environment.txt"), """
                mode=%s
                java=%s %s
                os=%s %s %s
                server=%s
                corpusSeed=7536687
                """.formatted(args[0], System.getProperty("java.vendor"), Runtime.version(),
                System.getProperty("os.name"), System.getProperty("os.version"), System.getProperty("os.arch"),
                String.join(" ", SERVER)));
        for (int round = 1; round <= plan.rounds(); round++) {
            boolean profiled = round <= plan.profiledRounds();
            for (String name : plan.order(round)) {
                Path run = Files.createDirectory(runs.resolve("%02d-%s".formatted(round, name)));
                IO.println(Instant.now() + " " + run + " at " + plan.rate() + " req/s, JFR " + profiled);
                run(name, round, run, plan.rate(), plan.warmup(), plan.seconds(), profiled);
                Analyzer.analyze(run);
                var metrics = read(run.resolve("metrics.properties"));
                if (args[0].equals("virtual") || args[0].equals("reactive")) {
                    Report.checkThreadType(name, metrics);
                }
                IO.println("Process CPU (us/quote) " + metrics.getProperty("totalMicros")
                        + ", sampled framework % " + metrics.getProperty("frameworkPct"));
                if (profiled && args[0].equals("benchmark") && Long.parseLong(metrics.getProperty("samples")) < 2000) {
                    throw new IOException("Too few CPU samples in " + run + ". Extend the common window.");
                }
            }
        }
        Report.generate(output);
    }

    record Plan(List<String> cases, int rate, int warmup, int seconds, int profiledRounds, boolean control) {
        private static int checkedRate(int rate) {
            if (rate < 100 || rate > 20_000) {
                throw new IllegalArgumentException("Use the benchmark target rate between 100 and 20000");
            }
            return rate;
        }

        static Plan dispatch(int rate) {
            return new Plan(DISPATCH, checkedRate(rate), 30, 40, 3, false);
        }

        static Plan virtual(int rate) {
            return new Plan(THREADS, checkedRate(rate), 20, 30, 4, false);
        }

        static Plan reactive(int rate) {
            return new Plan(REACTIVE, checkedRate(rate), 20, 30, 3, false);
        }

        int rounds() {
            return profiledRounds + (control ? 1 : 0);
        }

        List<String> order(int round) {
            var order = new ArrayList<String>();
            for (int i = 0; i < cases.size(); i++) {
                // Rotate three servers, or invert both factors in the four-case experiments.
                int position = cases.size() == 3 ? (i + round - 1) % cases.size() : i ^ ((round - 1) % 4);
                order.add(cases.get(position));
            }
            return order;
        }
    }

    static void checkSpring(Path app, boolean webflux) throws IOException {
        try (var jar = new JarFile(app.toFile())) {
            boolean mvc = jar.stream().anyMatch(e -> e.getName().startsWith("BOOT-INF/lib/spring-webmvc-"));
            boolean reactive = jar.stream().anyMatch(e -> e.getName().startsWith("BOOT-INF/lib/spring-webflux-"));
            if (mvc == webflux || reactive != webflux) {
                throw new IOException("Expected only the " + (webflux ? "WebFlux" : "MVC") + " web stack in " + app);
            }
        }
    }

    // Check the packaged method, since editing the source alone leaves the old dispatch policy in place.
    static void checkResource(Path runner, boolean eventLoop) throws IOException {
        var app = runner.resolveSibling("app/quarkus-app-1.0.0-SNAPSHOT.jar");
        if (!Files.isRegularFile(runner) || !Files.isRegularFile(app)) {
            throw new IOException("Build the Quarkus application first. Missing package at " + runner);
        }
        try (var jar = new JarFile(app.toFile())) {
            var entry = jar.getJarEntry("com/themainthread/quarkus/QuoteResource.class");
            if (entry == null) {
                throw new IOException("Missing QuoteResource in " + app);
            }
            var resource = ClassFile.of().parse(jar.getInputStream(entry).readAllBytes());
            boolean annotated = resource.methods().stream().filter(m -> m.methodName().equalsString("quote"))
                    .flatMap(m -> m.findAttribute(Attributes.runtimeVisibleAnnotations()).stream())
                    .flatMap(a -> a.annotations().stream())
                    .anyMatch(a -> a.className().equalsString("Lio/smallrye/common/annotation/NonBlocking;"));
            if (annotated != eventLoop) {
                throw new IOException("Add @NonBlocking only to QuoteResource.quote in target/event-loop and rebuild " + app);
            }
        }
    }

    private static int calibrate(Path output) throws Exception {
        int lowest = Integer.MAX_VALUE;
        var pilots = new ArrayList<String>();
        pilots.add("case,requestsPerSecond");
        for (String name : CASES) {
            var server = start(name, output.resolve(name + "-pilot.log"), true);
            try (var traffic = new Traffic()) {
                traffic.ready(server);
                traffic.verify();
                traffic.pilot(10);
                int capacity = traffic.pilot(10);
                IO.println(name + " pilot " + capacity + " req/s");
                pilots.add(name + "," + capacity);
                lowest = Math.min(lowest, capacity);
            } finally {
                stop(server);
            }
        }
        Files.write(output.resolve("pilot.csv"), pilots);
        if (lowest < 200) {
            throw new IOException("Pilot throughput too low. Check host and server logs.");
        }
        return Math.min(20_000, lowest / 200 * 100);
    }

    private static Process start(String name, Path log, boolean profiled) throws IOException {
        var command = new ArrayList<>(SERVER);
        command.add("-Dpricing.strategy=" + name.split("-")[1]);
        if (name.equals("spring-indexed-virtual")) {
            command.add("-Dspring.threads.virtual.enabled=true");
        }
        if (profiled) {
            command.add("-XX:StartFlightRecording=name=quotes,settings=measurement/cpu.jfc");
        }
        command.add("-jar");
        command.add(switch (name) {
            case "quarkus-indexed-loop" -> EVENT_LOOP;
            case "quarkus-indexed-virtual" -> VIRTUAL;
            case "quarkus-indexed", "quarkus-scan" -> QUARKUS;
            case "spring-indexed-webflux" -> WEBFLUX;
            case "spring-indexed", "spring-scan", "spring-indexed-virtual" -> SPRING;
            default -> throw new IllegalArgumentException("Unknown server " + name);
        });
        return new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
    }

    private static void stop(Process server) throws InterruptedException {
        server.destroy();
        if (!server.waitFor(10, TimeUnit.SECONDS)) {
            server.destroyForcibly().waitFor();
        }
    }

    private static long cpu(Process process) {
        return process.info().totalCpuDuration().orElseThrow().toNanos();
    }

    private static void run(String name, int round, Path run, int rate, int warmup, int seconds,
            boolean profiled) throws Exception {
        var server = start(name, run.resolve("server.log"), profiled);
        try (var traffic = new Traffic()) {
            traffic.ready(server);
            traffic.verify();
            if (warmup >= 10) {
                traffic.send(Math.min(1000, rate), 5);
                traffic.send(Math.min(5000, rate), 5);
                traffic.send(rate, warmup - 10);
            } else {
                traffic.send(rate, warmup);
            }
            long initialCpu = cpu(server);
            Instant start = Instant.now();
            long begin = System.nanoTime();
            var timings = traffic.send(rate, seconds);
            long elapsed = System.nanoTime() - begin;
            Instant end = Instant.now();
            long processNanos = cpu(server) - initialCpu;
            if (Math.abs(Duration.between(start, end).toNanos() - elapsed) > 100_000_000L) {
                throw new IOException("Clock jump during measurement");
            }
            if (profiled) {
                var dump = new ProcessBuilder("jcmd", Long.toString(server.pid()), "JFR.dump", "name=quotes",
                        "filename=" + run.resolve("recording.jfr")).inheritIO().start();
                if (dump.waitFor() != 0) {
                    throw new IOException("Could not save server recording");
                }
            }
            Arrays.sort(timings.latency());
            Arrays.sort(timings.lag());
            var info = new Properties();
            info.setProperty("case", name);
            info.setProperty("round", Integer.toString(round));
            info.setProperty("profiled", Boolean.toString(profiled));
            info.setProperty("start", start.toString());
            info.setProperty("end", end.toString());
            info.setProperty("processNanos", Long.toString(processNanos));
            info.setProperty("successes", Integer.toString(timings.latency().length));
            info.setProperty("warmupSeconds", Integer.toString(warmup));
            info.setProperty("seconds", Integer.toString(seconds));
            info.setProperty("targetRps", Integer.toString(rate));
            info.setProperty("rps", "%.3f".formatted(timings.latency().length * 1.0e9 / elapsed));
            for (int p : new int[] { 50, 95, 99 }) {
                info.setProperty("p" + p, "%.6f".formatted(Traffic.Timings.percentile(timings.latency(), p)));
            }
            double lag = Traffic.Timings.percentile(timings.lag(), 99);
            info.setProperty("lag99", "%.6f".formatted(lag));
            if (lag > 10) {
                throw new IOException("Driver late by more than 10 ms at p99. Check CPU contention.");
            }
            try (var out = Files.newOutputStream(run.resolve("run.properties"))) {
                info.store(out, "Latency and launch lag in milliseconds");
            }
        } finally {
            stop(server);
        }
    }

    static Properties read(Path path) throws IOException {
        var values = new Properties();
        try (var in = Files.newInputStream(path)) {
            values.load(in);
        }
        return values;
    }
}
