package com.themainthread.measure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LoopbackTest {
    private static final Instant BASE = Instant.parse("2026-01-01T00:00:00Z");
    private static final int SNAP = 128;
    private static final int TCP = 14 + 20;

    @TempDir
    Path dir;

    @BeforeEach
    void trial() throws IOException {
        Files.writeString(dir.resolve("run.properties"), """
                requests=5
                successes=5
                start=2026-01-01T00:00:00.000001Z
                end=2026-01-01T00:00:00.001012001Z
                """);
        Files.writeString(dir.resolve("observer.log"), """
                tcpdump: listening on lo, link-type EN10MB (Ethernet), snapshot length 128 bytes
                7 packets captured
                14 packets received by filter
                0 packets dropped by kernel
                """);
    }

    @Test
    void usesOnlyWindowedStartsInTimestampOrderWithStrictGapThresholds() throws IOException {
        for (var order : new ByteOrder[] { ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN }) {
            Files.write(dir.resolve("requests.pcap"), capture(order));
            analyze();
            var p = result();
            assertEquals("true", p.getProperty("verified"));
            assertEquals("7", p.getProperty("packets"));
            assertEquals("5", p.getProperty("posts"));
            assertEquals("0", p.getProperty("duplicates"));
            assertEquals("4", p.getProperty("gaps"));
            assertEquals("999", p.getProperty("p10Nanos"));
            assertEquals("10.000", p.getProperty("p50Us"));
            assertEquals("500001", p.getProperty("p90Nanos"));
            assertEquals("500.001", p.getProperty("p99Us"));
            assertEquals("500001", p.getProperty("maxNanos"));
            assertEquals("25.000000", p.getProperty("below10UsPct"));
            assertEquals("25.000000", p.getProperty("above500UsPct"));
            assertEquals(BASE.plusNanos(511_999), Instant.parse(p.getProperty("maxGapStart")));
            assertEquals(BASE.plusNanos(1_012_000), Instant.parse(p.getProperty("maxGapEnd")));
            assertEquals("offsetNanos\n", Files.readString(dir.resolve("loopback-dots.csv")));
            var histogram = Files.readAllLines(dir.resolve("loopback-histogram.csv"));
            assertEquals("0,10,1", histogram.get(1));
            assertEquals("10,20,1", histogram.get(2));
            assertEquals("500,510,2", histogram.get(51));
        }
    }

    @Test
    void showsTheFixedEightMillisecondsAndBucketsEveryGapIncludingOverflow() throws IOException {
        Files.writeString(dir.resolve("run.properties"), """
                requests=7
                successes=7
                start=2025-12-31T23:59:59.000001Z
                end=2026-01-01T00:00:00.009Z
                """);
        Files.write(dir.resolve("requests.pcap"), capture(ByteOrder.LITTLE_ENDIAN,
                999, 1000, 1000, 2_000_999, 4_000_999, 8_000_999, 8_001_000));
        analyze();
        assertEquals("offsetNanos\n0\n0\n1999999\n3999999\n7999999\n",
                Files.readString(dir.resolve("loopback-dots.csv")));
        var rows = Files.readAllLines(dir.resolve("loopback-histogram.csv"));
        assertEquals(202, rows.size());
        assertEquals("lowerUs,upperUs,gaps", rows.getFirst());
        assertEquals("0,10,3", rows.get(1));
        assertEquals("10,20,0", rows.get(2));
        assertEquals("1990,2000,1", rows.get(200));
        assertEquals("2000,,2", rows.getLast());
        assertEquals(6, rows.stream().skip(1).mapToInt(row -> Integer.parseInt(row.split(",")[2])).sum());
    }

    @Test
    void duplicatePortAndSequenceFailsEvenWithMatchingCounts() throws IOException {
        var data = capture(ByteOrder.LITTLE_ENDIAN);
        // Two connections reuse a sequence number. Make them share the port too.
        ByteBuffer.wrap(data).putShort(24 + 2 * (16 + SNAP) + 16 + TCP, (short) 40000);
        Files.write(dir.resolve("requests.pcap"), data);
        assertThrows(IOException.class, this::analyze);
        assertEquals("1", result().getProperty("duplicates"));
        assertFalse(result().containsKey("p50Us"));
    }

    @Test
    void rejectsDroppedPacketsMissingObserverSummaryAndUnmatchedCounts() throws IOException {
        Files.write(dir.resolve("requests.pcap"), capture(ByteOrder.LITTLE_ENDIAN));
        analyze();
        Path log = dir.resolve("observer.log");
        Files.writeString(log, "10 packets dropped by kernel\n");
        assertThrows(IOException.class, this::analyze);
        assertEquals("10", result().getProperty("dropped"));
        assertFalse(Files.exists(dir.resolve("loopback-dots.csv")));
        assertFalse(Files.exists(dir.resolve("loopback-histogram.csv")));
        Files.writeString(log, "7 packets captured\n");
        assertThrows(IOException.class, this::analyze);
        assertFalse(Files.exists(dir.resolve("loopback.properties")));
        Files.writeString(log, "0 packets dropped by kernel\n");
        Path run = dir.resolve("run.properties");
        String original = Files.readString(run);
        for (String key : new String[] { "requests", "successes" }) {
            Files.writeString(run, original.replace(key + "=5", key + "=4"));
            assertThrows(IOException.class, this::analyze);
            assertEquals("false", result().getProperty("verified"));
        }
    }

    @Test
    void rejectsUnsupportedFormatsMalformedPacketsAndTruncatedFiles() throws IOException {
        var capture = capture(ByteOrder.BIG_ENDIAN);
        int frame = 24 + 16;
        // Magic, Ethernet link type, IPv4 protocol, TCP port, header size, POST path.
        for (int offset : new int[] { 0, 23, frame + 23, frame + TCP + 3, frame + TCP + 12, frame + TCP + 38 }) {
            byte[] data = capture.clone();
            data[offset] = 0;
            Files.write(dir.resolve("requests.pcap"), data);
            assertThrows(IOException.class, this::analyze, "offset " + offset);
        }
        for (int length : new int[] { 23, 30, capture.length - 1 }) {
            Files.write(dir.resolve("requests.pcap"), Arrays.copyOf(capture, length));
            assertThrows(IOException.class, this::analyze);
        }
    }

    private void analyze() throws IOException {
        Loopback.main(new String[] { dir.toString() });
    }

    private Properties result() throws IOException {
        var p = new Properties();
        try (var in = Files.newInputStream(dir.resolve("loopback.properties"))) {
            p.load(in);
        }
        return p;
    }

    private static byte[] capture(ByteOrder order) {
        return capture(order, 999, 1000, 11_999, 1999, 511_999, 1_012_000, 1_012_001);
    }

    private static byte[] capture(ByteOrder order, int... offsets) {
        var file = ByteBuffer.allocate(24 + offsets.length * (16 + SNAP)).order(order);
        file.putInt(0xa1b23c4d).putShort((short) 2).putShort((short) 4).putLong(0).putInt(SNAP).putInt(1);
        for (int i = 0; i < offsets.length; i++) {
            file.putInt((int) BASE.getEpochSecond()).putInt(offsets[i]).putInt(SNAP).putInt(200);
            var frame = ByteBuffer.allocate(SNAP);
            frame.putShort(12, (short) 0x0800).put(14, (byte) 0x45).putShort(16, (short) 186).put(23, (byte) 6);
            frame.putInt(26, 0x7f000001).putInt(30, 0x7f000001);
            frame.putShort(TCP, (short) (i == 2 ? 40001 : 40000)).putShort(TCP + 2, (short) 8080);
            frame.putInt(TCP + 4, i == 2 ? 1 : i).put(TCP + 12, (byte) 0x80);
            frame.position(TCP + 32).put("POST /quotes HTTP/1.1\r\n".getBytes(StandardCharsets.US_ASCII));
            file.put(frame.array());
        }
        return file.array();
    }
}
