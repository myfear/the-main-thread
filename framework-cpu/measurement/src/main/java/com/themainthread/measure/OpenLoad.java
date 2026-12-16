package com.themainthread.measure;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

import io.hyperfoil.api.config.BenchmarkBuilder;
import io.hyperfoil.api.config.SessionLimitPolicy;
import io.hyperfoil.api.session.PhaseInstance;
import io.hyperfoil.api.session.Session;
import io.hyperfoil.api.statistics.StatisticsSnapshot;
import io.hyperfoil.core.handlers.DefragProcessor;
import io.hyperfoil.core.impl.EventLoopFactory;
import io.hyperfoil.core.impl.LocalSimulationRunner;
import io.hyperfoil.http.api.HttpMethod;
import io.hyperfoil.http.config.ConnectionStrategy;
import io.hyperfoil.http.config.HttpPluginBuilder;
import io.hyperfoil.http.steps.HttpStepCatalog;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** One local Hyperfoil runner per server JVM. Each arrival starts a new single-request session. */
public final class OpenLoad {
    private static final int CONNECTIONS = 768;
    private static final int SESSIONS = 2048;
    private static final List<Traffic.Example> CORPUS = Traffic.examples();
    private static final Map<String, Phase> PHASES = new ConcurrentHashMap<>();
    private static final String LOAD = "load";

    private OpenLoad() {
    }

    static final class Phase {
        final StatisticsSnapshot stats = new StatisticsSnapshot();
        final AtomicInteger issued = new AtomicInteger();
        final LongAdder valid = new LongAdder();
        final Map<Session, Traffic.Example> pending = new ConcurrentHashMap<>();
        final int rate;
        final int seconds;
        final long[] starts;
        final long[] due;
        final LongAdder clockMismatches = new LongAdder();
        volatile Instant epoch = Instant.EPOCH;
        volatile long origin;
        volatile long finished;
        volatile long end;
        volatile boolean limit;
        volatile Throwable error;
        volatile int peak;

        Phase(int rate, int seconds) {
            this.rate = rate;
            this.seconds = seconds;
            starts = new long[Math.addExact(Math.multiplyExact(rate, seconds), rate)];
            due = new long[starts.length];
        }

        ByteBuf body(Session session) {
            int index = issued.getAndIncrement();
            if (index >= starts.length) {
                throw new IllegalStateException("Arrivals exceeded the measurement buffer");
            }
            starts[index] = System.nanoTime() - origin;
            due[index] = session.scheduledStartNanoTime() - origin;
            var example = CORPUS.get(index % CORPUS.size());
            if (pending.putIfAbsent(session, example) != null) {
                throw new IllegalStateException("Already waiting for a response in this session");
            }
            return Unpooled.wrappedBuffer(example.payload());
        }

        void response(Session session, ByteBuf buf, int offset, int length) {
            var example = pending.remove(session);
            if (example != null && matches(example.expected(), buf, offset, length)) {
                valid.increment();
            } else {
                session.currentRequest().markInvalid();
            }
        }

        boolean correct() {
            return error == null && !limit && clockMismatches.sum() == 0
                    && finished > origin && end >= finished && pending.isEmpty()
                    && stats.requestCount > 0 && stats.requestCount == issued.get()
                    && stats.requestCount == stats.responseCount && valid.sum() == stats.responseCount
                    && stats.errors() == 0 && stats.invalid == 0;
        }

        void record(Properties p, String prefix) {
            p.setProperty(prefix + "planned", Long.toString((long) rate * seconds));
            p.setProperty(prefix + "issued", Integer.toString(issued.get()));
            p.setProperty(prefix + "clockMismatches", Long.toString(clockMismatches.sum()));
            p.setProperty(prefix + "requests", Integer.toString(stats.requestCount));
            p.setProperty(prefix + "responses", Integer.toString(stats.responseCount));
            p.setProperty(prefix + "successes", Long.toString(valid.sum()));
            p.setProperty(prefix + "invalid", Integer.toString(stats.invalid));
            p.setProperty(prefix + "errors", Long.toString(stats.errors()));
            p.setProperty(prefix + "connectionErrors", Integer.toString(stats.connectionErrors));
            p.setProperty(prefix + "timeouts", Integer.toString(stats.requestTimeouts));
            p.setProperty(prefix + "internalErrors", Integer.toString(stats.internalErrors));
            p.setProperty(prefix + "blockedNanos", Long.toString(stats.blockedTime));
            p.setProperty(prefix + "sessionLimit", Boolean.toString(limit));
            p.setProperty(prefix + "peakSessions", Integer.toString(peak));
            p.setProperty(prefix + "correct", Boolean.toString(correct()));
            p.setProperty(prefix + "phaseNanos", Long.toString(end - origin));
            p.setProperty(prefix + "drainNanos", Long.toString(finished > 0 && end >= finished ? end - finished : -1));
        }

        // Arrival diagnostics at request-body generation, not a wire timestamp or a latency correction.
        void pacing(Path output, Properties p) throws IOException {
            int n = Math.min(issued.get(), starts.length);
            if (n == 0) {
                return;
            }
            long[] lateness = new long[n];
            int[] buckets = new int[seconds + 1];
            int worst = 0;
            for (int i = 0; i < n; i++) {
                // Match by session. The three event loops can prepare bodies out of deadline order.
                lateness[i] = Math.max(0, starts[i] - due[i]);
                if (lateness[i] > lateness[worst]) {
                    worst = i;
                }
                buckets[(int) Math.min(seconds, starts[i] / 1_000_000_000L)]++;
            }
            p.setProperty("latestDue", epoch.plusNanos(due[worst]).toString());
            p.setProperty("latestPrepared", epoch.plusNanos(starts[worst]).toString());
            Arrays.sort(lateness);
            p.setProperty("pacing99Ms", Double.toString(Traffic.Timings.percentile(lateness, 99)));
            p.setProperty("pacingMaxMs", Double.toString(lateness[n - 1] / 1e6));
            p.setProperty("afterDeadline", Integer.toString(buckets[seconds]));
            var csv = new StringBuilder("second,requestBodies\n");
            for (int i = 0; i < buckets.length; i++) {
                csv.append(i).append(',').append(buckets[i]).append('\n');
            }
            Files.writeString(output.resolve("arrivals.csv"), csv);
        }
    }

    static boolean matches(byte[] expected, ByteBuf buf, int offset, int length) {
        if (expected.length != length) {
            return false;
        }
        for (int i = 0; i < length; i++) {
            if (buf.getByte(offset + i) != expected[i]) {
                return false;
            }
        }
        return true;
    }

    private static Phase phase(Session session) {
        return PHASES.get(session.phase().definition().name());
    }

    private static void configure(BenchmarkBuilder benchmark, String name, int rate, int seconds, String previous) {
        PHASES.put(name, new Phase(rate, seconds));
        var phase = benchmark.addPhase(name).constantRate(rate).duration(seconds * 1000L)
                .maxDuration(seconds * 1000L + 5000).variance(false).maxSessions(SESSIONS)
                .sessionLimitPolicy(SessionLimitPolicy.FAIL);
        if (previous != null) {
            phase.startAfterStrict(previous);
        }
        if (!LOAD.equals(name)) {
            phase.isWarmup(true);
        }
        var request = phase.scenario().initialSequence("quote").step(HttpStepCatalog.SC)
                .httpRequest(HttpMethod.POST).path("/quotes")
                .body((session, connection) -> phase(session).body(session));
        request.headers().header("Content-Type", "application/json");
        request.handler().status((response, status) -> {
            long intended = response.session.scheduledStartNanoTime();
            if (intended == -1 || response.startTimestampNanos() != intended) {
                phase(response.session).clockMismatches.increment();
            }
            if (status != 200) {
                response.markInvalid();
            }
        }).body(fragmented -> new DefragProcessor((session, bytes, offset, length, last) ->
                phase(session).response(session, bytes, offset, length)));
    }

    private static final class Window {
        CpuWindow cpu;
        Properties result;

        void start(int cores) {
            try {
                cpu = CpuWindow.begin(cores);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        synchronized void complete() {
            if (cpu != null && result == null) {
                try {
                    result = cpu.finish();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        String variant = args[0];
        int cores = Integer.parseInt(args[1]);
        int rate = Integer.parseInt(args[2]);
        int warmup = Integer.parseInt(args[3]);
        int duration = Integer.parseInt(args[4]);
        Path output = Path.of(args[5]);
        if (rate < 100 || rate > 150_000 || duration < 1 || warmup < 1
                || (long) rate * (warmup + (long) duration) > 10_000_000) {
            throw new IllegalArgumentException("Invalid rate or duration");
        }
        CpuWindow.begin(cores); // Fail before generating traffic if affinity is wrong.
        var jar = Path.of(args[8]);
        if (variant.startsWith("quarkus-")) {
            Experiment.checkResource(jar, variant.endsWith("-loop"));
        } else {
            Experiment.checkSpring(jar, variant.endsWith("-webflux"));
        }
        try (var traffic = new Traffic()) {
            traffic.ready(ProcessHandle.of(1).orElseThrow());
            traffic.verify();
        }

        var benchmark = BenchmarkBuilder.builder().name("shipping").threads(3);
        var plugin = benchmark.addPlugin(HttpPluginBuilder::new);
        plugin.ergonomics().compensateInternalLatency(true);
        plugin.http().host("127.0.0.1").port(8080)
                .allowHttp2(false).allowHttp1x(true).connectionStrategy(ConnectionStrategy.SHARED_POOL)
                .sharedConnections(CONNECTIONS).pipeliningLimit(1).useHttpCache(false).requestTimeout("3s");
        configure(benchmark, "ramp", Math.min(2000, rate), 5, null);
        configure(benchmark, "warmup", Math.min(rate, 10_000), warmup, "ramp");
        configure(benchmark, LOAD, rate, duration, "warmup");
        var window = new Window();
        var runner = new LocalSimulationRunner(benchmark.build(),
                (phase, step, metric, snapshot, countDown) -> PHASES.get(phase.name()).stats.add(snapshot),
                (name, min, max) -> PHASES.get(name).peak = Math.max(PHASES.get(name).peak, max), null) {
            @Override
            public void startPhase(String name) {
                if (LOAD.equals(name)) {
                    window.start(cores);
                }
                PHASES.get(name).epoch = Instant.now();
                PHASES.get(name).origin = System.nanoTime();
                super.startPhase(name);
            }
        };
        runner.setControllerListener((phase, status, limit, error, data) -> {
            var result = PHASES.get(phase.name());
            if (status == PhaseInstance.Status.FINISHED) {
                result.finished = System.nanoTime();
            } else if (status == PhaseInstance.Status.TERMINATED) {
                result.end = System.nanoTime();
                if (LOAD.equals(phase.name())) {
                    window.complete();
                }
            }
            if (error != null) {
                result.error = error;
            }
            if (limit) {
                result.limit = true;
            }
            return CompletableFuture.completedFuture(null);
        });
        RuntimeException failure = null;
        try {
            runner.run();
        } catch (RuntimeException e) {
            failure = e;
        } finally {
            window.complete();
        }
        var p = window.result == null ? new Properties() : window.result;
        if (window.result != null) {
            window.cpu.save(output);
        }
        p.setProperty("case", variant);
        p.setProperty("hyperfoil", "0.30.0");
        p.setProperty("latencyOrigin", "session.scheduledStartNanoTime");
        p.setProperty("targetRps", Integer.toString(rate));
        p.setProperty("seconds", Integer.toString(duration));
        p.setProperty("warmupSeconds", Integer.toString(warmup + 5));
        p.setProperty("transport", EventLoopFactory.INSTANCE.socketChannel().getName());
        p.setProperty("profiled", args[6]);
        p.setProperty("round", args[7]);
        var load = PHASES.get(LOAD);
        load.record(p, "");
        PHASES.get("ramp").record(p, "ramp.");
        PHASES.get("warmup").record(p, "warmup.");
        load.pacing(output, p);
        for (int percentile : new int[] { 50, 95, 99 }) {
            p.setProperty("p" + percentile, Double.toString(load.stats.histogram.getValueAtPercentile(percentile) / 1e6));
        }
        boolean ok = failure == null && window.result != null && PHASES.values().stream().allMatch(Phase::correct);
        p.setProperty("complete", Boolean.toString(ok));
        try (var out = Files.newOutputStream(output.resolve("run.properties"))) {
            p.store(out, "Hyperfoil 0.30.0, constantRate, variance=false, 3 threads, 768 connections, 2048 sessions");
        }
        IO.println(variant + " " + p);
        if (!ok) {
            throw new IllegalStateException("Incomplete load. Inspect run.properties and the client log.", failure);
        }
    }
}
