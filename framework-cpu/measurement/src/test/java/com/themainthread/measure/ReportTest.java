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

import com.themainthread.measure.Report.Run;
import com.themainthread.measure.Report.Stats;

class ReportTest {
    @TempDir
    Path output;

    @Test
    void summarizesOddEvenAndSingleRuns() {
        assertEquals(new Stats(7, 1, 10), Stats.of(10, 1, 7));
        assertEquals(new Stats(4.5, 1, 10), Stats.of(10, 1, 7, 2));
        assertEquals(new Stats(2, 2, 2), Stats.of(2));
        assertThrows(IllegalArgumentException.class, Stats::of);
    }

    @Test
    void matchesRoundsAndCalculatesTheMedianOfTheirDifferences() throws IOException {
        var left = List.of(run("quarkus-scan", 1, 10), run("quarkus-scan", 2, 11),
                run("quarkus-scan", 3, 30), run("quarkus-scan", 4, 90), run("quarkus-scan", 5, 12));
        var right = List.of(run("spring-scan", 2, 4), run("spring-scan", 3, 10),
                run("spring-scan", 1, 12), run("spring-scan", 5, 10));
        right.getLast().data().setProperty("targetRps", "2000");
        var pairs = Report.pairs(left, right);
        assertEquals(3, pairs.size());
        assertEquals(-2, pairs.getFirst().delta("totalMicros"));
        assertEquals(new Stats(7, -2, 20),
                Stats.of(pairs.stream().mapToDouble(pair -> pair.delta("totalMicros")).toArray()));
    }

    @Test
    void smokeReportFlagsShortRunsWithoutControls() throws IOException {
        Files.writeString(output.resolve("environment.txt"), "mode=smoke\n");
        Report.write(output, List.of(run("quarkus-scan", 1, 17), run("spring-scan", 1, 21)));
        var report = Files.readString(output.resolve("report.md"));
        assertTrue(report.contains("Smoke test only"));
        assertTrue(report.contains("No unprofiled runs"));
        assertTrue(report.contains("quarkus-scan − spring-scan | 1 | +0.000 | +0.000 | +0.000 | +0.000 | -4.000"));
        assertEquals(26, Files.readAllLines(output.resolve("runs.csv")).getFirst().split(",").length);
    }

    @Test
    void comparesTheLoopWithBothContemporaneousServers() throws IOException {
        Files.writeString(output.resolve("environment.txt"), "mode=dispatch\n");
        Report.write(output, List.of(run("quarkus-indexed", 1, 70), run("spring-indexed", 1, 45),
                run("quarkus-indexed-loop", 1, 20)));
        var report = Files.readString(output.resolve("report.md"));
        assertTrue(report.contains("Indexed dispatch comparison"));
        assertTrue(report.contains("Partial experiment"));
        assertTrue(report.contains("quarkus-indexed-loop − quarkus-indexed | 1 | +0.000 | +0.000 | +0.000 | +0.000 | -50.000"));
        assertTrue(report.contains("quarkus-indexed-loop − spring-indexed | 1 | +0.000 | +0.000 | +0.000 | +0.000 | -25.000"));
    }

    @Test
    void checksThreadEvidenceAndComparesVirtualWithEachDefault() throws IOException {
        Files.writeString(output.resolve("environment.txt"), "mode=virtual\n");
        var spring = run("spring-indexed", 1, 45);
        var virtual = run("spring-indexed-virtual", 1, 50);
        spring.data().setProperty("quotePlatform", "12");
        virtual.data().setProperty("quoteVirtual", "9");
        Report.write(output, List.of(spring, virtual));
        var report = Files.readString(output.resolve("report.md"));
        assertTrue(report.contains("spring-indexed-virtual · 1 | 0 | 9 | 0 |  | Matched"));
        assertTrue(report.contains("spring-indexed-virtual − spring-indexed | 1 | +0.000 | +0.000 | +0.000 | +0.000 | +5.000"));
        virtual.data().setProperty("quotePlatform", "1");
        var csv = Files.readString(output.resolve("runs.csv"));
        assertThrows(IOException.class, () -> Report.write(output, List.of(virtual)));
        assertEquals(csv, Files.readString(output.resolve("runs.csv")));
        assertEquals(report, Files.readString(output.resolve("report.md")));
    }

    @Test
    void missingSamplesCannotConfirmTheExecutionModel() throws IOException {
        Files.writeString(output.resolve("environment.txt"), "mode=reactive\n");
        Report.write(output, List.of(run("spring-indexed-webflux", 1, 35), run("spring-indexed", 1, 45)));
        var report = Files.readString(output.resolve("report.md"));
        assertTrue(report.contains("Inconclusive"));
        assertTrue(report.contains("spring-indexed-webflux − spring-indexed"));
    }

    @Test
    void poolsLeafWeightsAndKeepsControlsOutOfProfiledSummaries() throws IOException {
        Files.writeString(output.resolve("environment.txt"), "mode=benchmark\n");
        var first = run("quarkus-scan", 1, 20);
        var second = run("quarkus-scan", 2, 24);
        var control = run("quarkus-scan", 6, 18);
        control.data().setProperty("profiled", "false");
        Report.write(output, List.of(first, second, control));
        var report = Files.readString(output.resolve("report.md"));
        assertTrue(report.contains("22.000 [20.000, 24.000]"));
        assertTrue(report.contains("quarkus-scan · 6 | 22.000 | 18.000 | +4.000"));
        assertTrue(report.contains("**FRAMEWORK** | `io.quarkus.Dispatch.run` | 0.020 | 6.25"));
        assertFalse(report.contains("java.util.Other.work"));
    }

    private Run run(String name, int round, int cpu) throws IOException {
        var directory = Files.createDirectory(output.resolve(name + "-" + round));
        var data = new Properties();
        data.setProperty("case", name);
        data.setProperty("round", Integer.toString(round));
        data.setProperty("profiled", "true");
        data.setProperty("totalMicros", Integer.toString(cpu));
        data.setProperty("sampledNanos", "160000000");
        data.setProperty("unflaggedFrameworkPct", "0.5");
        data.setProperty("targetRps", "1000");
        data.setProperty("quotePlatform", "0");
        data.setProperty("quoteVirtual", "0");
        data.setProperty("quoteMissing", "0");
        data.setProperty("exampleThread", "");
        for (String key : List.of("seconds", "successes", "rps", "warmupSeconds", "processNanos", "p50", "p95",
                "p99", "lag99", "frameworkPct", "frameworkMicros", "stackPct", "stackMicros", "appPct", "appMicros",
                "samples", "frameworkSamples", "failed", "biased", "lost", "dataLoss", "unknownSamples", "coveragePct")) {
            data.setProperty(key, "1");
        }
        Files.writeString(directory.resolve("methods.csv"), """
                category,samples,nanos,pct,microsPerRequest,method
                JDK,3,30000000,0,0,"java.util.A.work()V"
                JDK,3,30000000,0,0,"java.util.B.work()V"
                JDK,3,30000000,0,0,"java.util.C.work()V"
                JDK,3,30000000,0,0,"java.util.D.work()V"
                JDK,2,20000000,0,0,"java.util.E.work()V"
                JDK,1,10000000,0,0,"java.util.Other.work()V"
                FRAMEWORK,1,10000000,0,0,"io.quarkus.Dispatch.run()V"
                """);
        return new Run(directory, data);
    }
}
