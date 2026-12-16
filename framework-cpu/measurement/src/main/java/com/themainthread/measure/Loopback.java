package com.themainthread.measure;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Pattern;
import java.util.stream.LongStream;

/** Offline diagnostic for tcpdump's nanosecond pcap of POST /quotes starts on Linux lo. */
public final class Loopback {
    private static final byte[] POST = "POST /quotes ".getBytes(StandardCharsets.US_ASCII);
    private static final Pattern DROPS = Pattern.compile("(?m)^\\h*(\\d+) packets? dropped by kernel\\h*$");
    private static final long SECOND = 1_000_000_000L;

    private Loopback() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 1) {
            throw new IllegalArgumentException("Expected a trial directory");
        }
        Path dir = Path.of(args[0]);
        Path summary = dir.resolve("loopback.properties");
        Path dots = dir.resolve("loopback-dots.csv");
        Path histogram = dir.resolve("loopback-histogram.csv");
        Files.deleteIfExists(summary);
        Files.deleteIfExists(dots);
        Files.deleteIfExists(histogram);
        var run = new Properties();
        try (var in = Files.newInputStream(dir.resolve("run.properties"))) {
            run.load(in);
        }
        long start = nanos(run.getProperty("start"));
        long end = nanos(run.getProperty("end"));
        int requests = Integer.parseInt(run.getProperty("requests"));
        int successes = Integer.parseInt(run.getProperty("successes"));
        var drops = DROPS.matcher(Files.readString(dir.resolve("observer.log")));
        require(drops.find(), "Missing tcpdump kernel drop count");
        long dropped = Long.parseLong(drops.group(1));
        require(!drops.find(), "Multiple tcpdump summaries");
        require(start < end, "Invalid capture window");

        var result = new Properties();
        var times = LongStream.builder();
        var keys = LongStream.builder();
        int packets = read(dir.resolve("requests.pcap"), start, end, times, keys);
        long[] ids = keys.build().toArray();
        Arrays.sort(ids);
        int duplicates = 0;
        for (int i = 1; i < ids.length; i++) {
            if (ids[i] == ids[i - 1]) {
                duplicates++;
            }
        }
        boolean verified = dropped == 0 && duplicates == 0 && ids.length == requests && requests == successes
                && requests >= 2;
        result.setProperty("verified", Boolean.toString(verified));
        result.setProperty("packets", Integer.toString(packets));
        result.setProperty("posts", Integer.toString(ids.length));
        result.setProperty("requests", Integer.toString(requests));
        result.setProperty("successes", Integer.toString(successes));
        result.setProperty("duplicates", Integer.toString(duplicates));
        result.setProperty("dropped", Long.toString(dropped));
        try {
            if (verified) {
                // Different CPUs may enqueue packets out of timestamp order.
                long[] arrivals = times.build().toArray();
                Arrays.sort(arrivals);
                long[] gaps = gaps(arrivals, result);
                writeCharts(dots, histogram, start, arrivals, gaps);
            }
            try (var out = Files.newOutputStream(summary)) {
                result.store(out, "Loopback POST starts in [start,end), nearest-rank adjacent gaps");
            }
        } catch (IOException e) {
            Files.deleteIfExists(summary);
            Files.deleteIfExists(dots);
            Files.deleteIfExists(histogram);
            throw e;
        }
        require(verified, "Unverified capture " + result);
        IO.println(dir + " " + result);
    }

    private static long nanos(String text) {
        Instant time = Instant.parse(text);
        return Math.addExact(Math.multiplyExact(time.getEpochSecond(), SECOND), time.getNano());
    }

    private static void require(boolean valid, String message) throws IOException {
        if (!valid) {
            throw new IOException(message);
        }
    }

    private static int read(Path path, long start, long end, LongStream.Builder times, LongStream.Builder keys)
            throws IOException {
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
            var header = ByteBuffer.allocate(24);
            in.readFully(header.array());
            header.order(switch (header.getInt(0)) {
                case 0xa1b23c4d -> ByteOrder.BIG_ENDIAN;
                case 0x4d3cb2a1 -> ByteOrder.LITTLE_ENDIAN;
                default -> throw new IOException("Expected nanosecond-resolution classic pcap");
            });
            require(header.getShort(4) == 2 && header.getShort(6) == 4 && header.getInt(20) == 1,
                    "Expected pcap 2.4 with Ethernet link type");
            int snap = header.getInt(16);
            require(snap >= 54 + POST.length && snap <= 65536, "Unexpected pcap snapshot length");
            var packet = ByteBuffer.allocate(snap); // IP and TCP always use network byte order.
            int packets = 0;
            int n;
            while ((n = in.readNBytes(header.array(), 0, 16)) != 0) {
                require(n == 16, "Truncated packet header");
                int fraction = header.getInt(4);
                int length = header.getInt(8);
                int original = header.getInt(12);
                require(fraction >= 0 && fraction < SECOND, "Invalid pcap timestamp");
                require(length >= 54 + POST.length && length == Math.min(original, snap), "Invalid capture length");
                in.readFully(packet.array(), 0, length);
                long id = requestId(packet.limit(length), original);
                long time = Integer.toUnsignedLong(header.getInt(0)) * SECOND + fraction;
                if (time >= start && time < end) {
                    times.add(time);
                    keys.add(id);
                }
                packets++;
            }
            return packets;
        }
    }

    // The filter should deliver one unfragmented IPv4/TCP request start per packet.
    private static long requestId(ByteBuffer frame, int original) throws IOException {
        int ip = 14;
        int tcp = ip + 4 * (frame.get(ip) & 15);
        require(frame.getShort(12) == 0x0800 && (frame.get(ip) & 0xf0) == 0x40 && frame.get(ip + 9) == 6
                && frame.get(ip + 12) == 127 && frame.get(ip + 16) == 127 && (frame.getShort(ip + 6) & 0x3fff) == 0
                && ip + Short.toUnsignedInt(frame.getShort(ip + 2)) == original
                && tcp >= ip + 20 && tcp + 20 <= frame.limit(), "Expected loopback IPv4/TCP packet");
        int body = tcp + 4 * ((frame.get(tcp + 12) & 0xf0) >>> 4);
        require(frame.getShort(tcp + 2) == 8080 && body >= tcp + 20 && body + POST.length <= frame.limit()
                && Arrays.equals(frame.array(), body, body + POST.length, POST, 0, POST.length),
                "Expected TCP payload beginning POST /quotes on port 8080");
        return (long) Short.toUnsignedInt(frame.getShort(tcp)) << 32 | Integer.toUnsignedLong(frame.getInt(tcp + 4));
    }

    private static long[] gaps(long[] times, Properties result) {
        int count = times.length - 1;
        long[] gaps = new long[count];
        int largest = 0;
        int below = 0;
        int above = 0;
        for (int i = 0; i < count; i++) {
            gaps[i] = times[i + 1] - times[i];
            if (gaps[i] > gaps[largest]) {
                largest = i;
            }
            if (gaps[i] < 10_000) {
                below++;
            }
            if (gaps[i] > 500_000) {
                above++;
            }
        }
        result.setProperty("gaps", Integer.toString(count));
        result.setProperty("below10UsPct", String.format(Locale.ROOT, "%.6f", 100.0 * below / count));
        result.setProperty("above500UsPct", String.format(Locale.ROOT, "%.6f", 100.0 * above / count));
        result.setProperty("maxGapStart", Instant.ofEpochSecond(0, times[largest]).toString());
        result.setProperty("maxGapEnd", Instant.ofEpochSecond(0, times[largest + 1]).toString());
        Arrays.sort(gaps);
        for (int rank : new int[] { 10, 50, 90, 99, 100 }) {
            String name = rank == 100 ? "max" : "p" + rank;
            long gap = gaps[(int) ((rank * (long) count - 1) / 100)];
            result.setProperty(name + "Nanos", Long.toString(gap));
            result.setProperty(name + "Us", String.format(Locale.ROOT, "%.3f", gap / 1000.0));
        }
        return gaps;
    }

    private static void writeCharts(Path dots, Path histogram, long start, long[] arrivals, long[] gaps)
            throws IOException {
        // Use the same eight milliseconds of every trial, regardless of the observed gaps.
        var points = new StringBuilder("offsetNanos\n");
        for (long time : arrivals) {
            long offset = time - start - SECOND;
            if (offset >= 8_000_000) {
                break;
            }
            if (offset >= 0) {
                points.append(offset).append('\n');
            }
        }
        Files.writeString(dots, points);

        int[] counts = new int[201];
        for (long gap : gaps) {
            counts[(int) Math.min(200, gap / 10_000)]++;
        }
        var rows = new StringBuilder("lowerUs,upperUs,gaps\n");
        for (int i = 0; i < 200; i++) {
            rows.append(i * 10).append(',').append((i + 1) * 10).append(',').append(counts[i]).append('\n');
        }
        rows.append("2000,,").append(counts[200]).append('\n');
        Files.writeString(histogram, rows);
    }
}
