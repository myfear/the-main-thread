package com.themainthread.measure;

import static com.themainthread.measure.Analyzer.category;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.themainthread.measure.Analyzer.Category;

import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.Recording;
import jdk.jfr.Timespan;
import jdk.jfr.consumer.RecordingFile;

class AnalyzerTest {
    @TempDir
    Path run;

    @Test
    void generatedCodeTakesPrecedenceOverItsPackage() {
        assertEquals(Category.GENERATED, category("com.themainthread.quarkus.Resource$quarkusrestinvoker$post_1"));
        assertEquals(Category.GENERATED, category("com.themainthread.quote.Pricing_ClientProxy"));
        assertEquals(Category.GENERATED, category("io.quarkus.resteasy.reactive.server.runtime.ServerRestHandlerDispatcher$Generated"));
        assertEquals(Category.GENERATED, category("org.springframework.Foo$$SpringCGLIB$$0"));
        assertEquals(Category.GENERATED, category("jdk.proxy2.$Proxy24"));
        assertEquals(Category.FRAMEWORK, category("org.springframework.web.DispatcherServlet"));
        assertEquals(Category.FRAMEWORK, category("io.quarkus.arc.Arc"));
        assertEquals(Category.FRAMEWORK, category("org.jboss.resteasy.reactive.server.Request"));
        assertEquals(Category.HTTP, category("io.netty.buffer.ByteBuf"));
        assertEquals(Category.HTTP, category("io.vertx.core.Context"));
        assertEquals(Category.HTTP, category("reactor.netty.http.server.HttpServerOperations"));
        assertEquals(Category.HTTP, category("org.apache.coyote.Request"));
        assertEquals(Category.JSON, category("tools.jackson.databind.ObjectWriter"));
        assertEquals(Category.JSON, category("com.fasterxml.jackson.core.JsonParser"));
        assertEquals(Category.JSON, category("com.themainthread.quote.Quote$quarkusjacksonserializer"));
        assertEquals(Category.JSON, category("com.themainthread.quote.QuoteRequest$quarkusjacksondeserializer"));
        assertEquals(Category.CORE, category("com.themainthread.quote.Pricing"));
        assertEquals(Category.ADAPTER, category("com.themainthread.spring.QuoteController"));
        assertEquals(Category.JDK, category("java.util.ArrayList"));
        assertEquals(Category.OTHER, category("io.quarkuslike.NotQuarkus"));
    }

    // Test the recording reader on any OS with deterministic, explicitly synthetic events.
    @Name("jdk.CPUTimeSample")
    static class Sample extends Event {
        @Timespan(Timespan.NANOSECONDS)
        long samplingPeriod;
        boolean failed;
        boolean biased;

        Sample(long nanos) {
            samplingPeriod = nanos;
        }
    }

    @Name("jdk.CPUTimeSamplesLost")
    static class Lost extends Event {
        int lostSamples = 3;
    }

    @Name("jdk.DataLoss")
    static class DataLoss extends Event {
        long amount = 512;
    }

    static class Handler_ClientProxy {
        static void emit() {
            var sample = new Sample(20_000_000);
            sample.biased = true;
            sample.commit();
        }
    }

    @Test
    void weightsOnlyTheLeafInAHalfOpenWindowAndRetainsFailedWalks() throws IOException {
        var path = run.resolve("recording.jfr");
        try (var recording = new Recording()) {
            recording.enable(Sample.class).withStackTrace();
            recording.enable(Lost.class);
            recording.enable(DataLoss.class);
            recording.start();
            new Sample(500_000_000).commit(); // warmup
            Handler_ClientProxy.emit();
            new Sample(10_000_000).commit();
            var failed = new Sample(10_000_000);
            failed.failed = true;
            failed.commit();
            new Lost().commit();
            new DataLoss().commit();
            new Sample(600_000_000).commit(); // exactly at end
            recording.stop();
            recording.dump(path);
        }
        var times = RecordingFile.readAllEvents(path).stream()
                .filter(event -> event.getEventType().getName().equals("jdk.CPUTimeSample"))
                .map(event -> event.getStartTime()).sorted().toList();
        properties(true, times.get(1), times.getLast());
        Analyzer.analyze(run);
        var result = metrics();
        assertEquals("3", result.getProperty("samples"));
        assertEquals("1", result.getProperty("failed"));
        assertEquals("1", result.getProperty("biased"));
        assertEquals("20000000", result.getProperty("unflaggedNanos"));
        assertEquals("0.000000", result.getProperty("unflaggedFrameworkPct"));
        assertEquals("3", result.getProperty("lost"));
        assertEquals("512", result.getProperty("dataLoss"));
        assertEquals("1", result.getProperty("unknownSamples"));
        assertEquals("0", result.getProperty("frameworkSamples"));
        assertEquals(50, Double.parseDouble(result.getProperty("stackPct")));
        assertEquals(25, Double.parseDouble(result.getProperty("appPct")));
        assertEquals(20, Double.parseDouble(result.getProperty("stackMicros")));
        assertEquals(80, Double.parseDouble(result.getProperty("coveragePct")));
        assertTrue(Files.readString(run.resolve("categories.csv")).contains("UNKNOWN,1,10000000,"));
        assertTrue(Files.readString(run.resolve("categories.csv")).contains("GENERATED,1,20000000,50.000000,20.000000,1,20000000"));
        assertTrue(Files.readAllLines(run.resolve("methods.csv")).get(1).contains("Handler_ClientProxy.emit"));

        properties(true, Instant.EPOCH, Instant.EPOCH.plusSeconds(1));
        assertThrows(IOException.class, () -> Analyzer.analyze(run));
    }

    @Test
    void rejectsRecordingWithOnlyFailedSamples() throws IOException {
        try (var recording = new Recording()) {
            recording.enable(Sample.class);
            recording.start();
            var sample = new Sample(10_000_000);
            sample.failed = true;
            sample.commit();
            recording.stop();
            recording.dump(run.resolve("recording.jfr"));
            properties(true, recording.getStartTime(), recording.getStopTime().plusSeconds(1));
        }
        assertThrows(IOException.class, () -> Analyzer.analyze(run));
    }

    @Test
    void unprofiledControlReportsOnlyProcessCpu() throws IOException {
        properties(false, Instant.EPOCH, Instant.EPOCH.plusSeconds(1));
        Analyzer.analyze(run);
        var result = metrics();
        assertEquals(50, Double.parseDouble(result.getProperty("totalMicros")));
        assertEquals("", result.getProperty("frameworkMicros"));
        assertEquals("", result.getProperty("samples"));
        assertEquals(1, Files.readAllLines(run.resolve("categories.csv")).size());
        assertEquals(1, Files.readAllLines(run.resolve("methods.csv")).size());
    }

    @Test
    void rejectsMissingRecordingAndInvalidWindow() throws IOException {
        properties(true, Instant.EPOCH, Instant.EPOCH.plusSeconds(1));
        assertThrows(IOException.class, () -> Analyzer.analyze(run));
        properties(false, Instant.EPOCH, Instant.EPOCH);
        assertThrows(IOException.class, () -> Analyzer.analyze(run));
    }

    private void properties(boolean profiled, Instant start, Instant end) throws IOException {
        Files.writeString(run.resolve("run.properties"), """
                profiled=%s
                start=%s
                end=%s
                successes=1000
                processNanos=50000000
                """.formatted(profiled, start, end));
    }

    private Properties metrics() throws IOException {
        var result = new Properties();
        try (var input = Files.newInputStream(run.resolve("metrics.properties"))) {
            result.load(input);
        }
        return result;
    }
}
