package com.themainthread.measure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CpuWindowTest {
    @TempDir
    Path root;
    private Path proc;
    private Path server;
    private Path client;

    @BeforeEach
    void prepare() throws IOException {
        proc = root.resolve("proc");
        server = Files.createDirectories(proc.resolve("1/root/sys/fs/cgroup"));
        client = Files.createDirectories(root.resolve("client"));
        Files.createDirectory(proc.resolve("self"));
        side(server, proc.resolve("1/status"), "0-1");
        side(client, proc.resolve("self/status"), "4-7");
        ticks("0 0 0 0 0 0 0 0 0 0", "0 0 0 0 0 0 0 0 0 0");
    }

    private static void side(Path group, Path status, String cpus) throws IOException {
        Files.writeString(group.resolve("cpu.max"), "max 100000\n");
        Files.writeString(group.resolve("cpuset.cpus.effective"), cpus + "\n");
        Files.writeString(status, "Name:\tunused\nCpus_allowed_list:\t" + cpus + "\n");
        Files.writeString(group.resolve("cpu.stat"), "usage_usec 10\nnr_throttled 2\nthrottled_usec 30\n");
    }

    private void ticks(String serverTicks, String clientTicks) throws IOException {
        var stats = new StringBuilder("cpu  0 0 0 0 0 0 0 0 0 0\n");
        for (int i = 0; i < 8; i++) {
            stats.append("cpu").append(i).append(' ').append(i < 4 ? serverTicks : clientTicks).append('\n');
        }
        Files.writeString(proc.resolve("stat"), stats.toString());
    }

    private CpuWindow begin(int count) throws IOException {
        return new CpuWindow(count, proc, client, ProcessHandle.current());
    }

    @Test
    void samplesBothGroupsAndKeepsProcessAndGuestTimesSeparate() throws IOException {
        var out = root.resolve("results");
        var pressure = server.resolve("cpu.pressure");
        Files.writeString(pressure, "some avg10=0.01 total=8\nfull avg10=0.00 total=4\n");
        var window = begin(2);
        assertThrows(IllegalStateException.class, () -> window.save(out));
        Files.writeString(server.resolve("cpu.stat"), "usage_usec 250\nnr_throttled 5\nthrottled_usec 80\n");
        Files.writeString(client.resolve("cpu.stat"), "usage_usec 410\nnr_throttled 2\nthrottled_usec 30\n");
        Files.writeString(pressure, "some avg10=0.01 total=18\nfull avg10=0.00 total=6\n");
        ticks("10 5 5 60 10 2 3 5 1 1", "5 0 5 90 0 0 0 0 0 0");
        var result = window.finish();
        assertFalse(Files.exists(out));
        assertEquals("2", result.getProperty("serverCpus"));
        assertEquals("4", result.getProperty("clientCpus"));
        assertEquals("240", result.getProperty("serverUsageUs"));
        assertEquals("400", result.getProperty("clientUsageUs"));
        assertEquals("3", result.getProperty("serverThrottled"));
        assertEquals("50", result.getProperty("serverThrottledUs"));
        assertEquals("0", result.getProperty("clientThrottled"));
        assertEquals("0", result.getProperty("clientThrottledUs"));
        assertEquals("10", result.getProperty("serverPressureSomeUs"));
        assertEquals("2", result.getProperty("serverPressureFullUs"));
        assertFalse(result.containsKey("clientPressureSomeUs"));
        assertEquals("25.000", result.getProperty("serverGuestBusyPct"));
        assertEquals("10.000", result.getProperty("clientGuestBusyPct"));
        assertTrue(Long.parseLong(result.getProperty("processNanos")) >= 0);
        assertTrue(Long.parseLong(result.getProperty("clientNanos")) >= 0);
        assertTrue(Long.parseLong(result.getProperty("elapsedNanos")) > 0);
        assertFalse(Instant.parse(result.getProperty("end")).isBefore(Instant.parse(result.getProperty("start"))));
        assertThrows(IllegalStateException.class, window::finish);
        window.save(out);
        var before = read(out.resolve("cpu-before.properties"));
        var after = read(out.resolve("cpu-after.properties"));
        assertEquals("0-1", before.getProperty("server.Cpus_allowed_list"));
        assertEquals("4-7", after.getProperty("client.cpuset.cpus.effective"));
        assertEquals(result.getProperty("start"), before.getProperty("instant"));
        assertEquals(result.getProperty("end"), after.getProperty("instant"));
        assertEquals(Files.readString(pressure), after.getProperty("server.cpu.pressure"));
        assertFalse(before.toString().contains("unused"));
    }

    private static Properties read(Path path) throws IOException {
        var properties = new Properties();
        try (var in = Files.newInputStream(path)) {
            properties.load(in);
        }
        return properties;
    }

    @Test
    void checksClientAndServerAffinityAndQuotaAtBothEnds() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> begin(3));
        assertThrows(IOException.class, () -> begin(4));
        side(server, proc.resolve("1/status"), "0");
        var one = begin(1);
        Files.writeString(proc.resolve("self/status"), "Cpus_allowed_list: 0-7\n");
        assertThrows(IOException.class, one::finish);
        side(server, proc.resolve("1/status"), "0-3");
        side(client, proc.resolve("self/status"), "4-7");
        var four = begin(4);
        Files.writeString(server.resolve("cpu.max"), "400000 100000\n");
        assertThrows(IOException.class, four::finish);
        assertThrows(IOException.class, () -> begin(4));
    }

    @Test
    void rejectsMissingAndDecreasingCpuCounters() throws IOException {
        var window = begin(2);
        Files.writeString(client.resolve("cpu.stat"), "usage_usec 9\nnr_throttled 2\nthrottled_usec 30\n");
        assertThrows(IOException.class, window::finish);
        Files.writeString(client.resolve("cpu.stat"), "usage_usec 100\nnr_throttled 2\n");
        assertThrows(IOException.class, () -> begin(2));
    }
}
