package com.themainthread.measure;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Locale;
import java.util.Properties;

/** Sample Linux cgroup v2 and the two JVMs in the shared PID namespace. */
public final class CpuWindow {
    private static final int CLIENT_FIRST = 4;
    private static final int CLIENT_CPUS = 4;
    private final int serverCpus;
    private final Path proc;
    private final Path clientGroup;
    private final ProcessHandle server;
    private final ProcessHandle client = ProcessHandle.current();
    private final Properties before;
    private Properties after;

    public static CpuWindow begin(int serverCpus) throws IOException {
        var server = ProcessHandle.of(1).orElseThrow(() -> new IOException("Cannot see the server at PID 1"));
        if (server.equals(ProcessHandle.current())) {
            throw new IOException("The client must join the server PID namespace");
        }
        return new CpuWindow(serverCpus, Path.of("/proc"), Path.of("/sys/fs/cgroup"), server);
    }

    CpuWindow(int serverCpus, Path proc, Path clientGroup, ProcessHandle server) throws IOException {
        if (serverCpus != 1 && serverCpus != 2 && serverCpus != 4) {
            throw new IllegalArgumentException("Use 1, 2 or 4 server CPUs");
        }
        this.serverCpus = serverCpus;
        this.proc = proc;
        this.clientGroup = clientGroup;
        this.server = server;
        before = snapshot(true);
    }

    public Properties finish() throws IOException {
        if (after != null) {
            throw new IllegalStateException("CPU window has already closed");
        }
        after = snapshot(false);
        var result = new Properties();
        result.setProperty("start", before.getProperty("instant"));
        result.setProperty("end", after.getProperty("instant"));
        result.setProperty("elapsedNanos", Long.toString(number(after, "mono") - number(before, "mono")));
        result.setProperty("processNanos", delta("serverNanos"));
        result.setProperty("clientNanos", delta("clientNanos"));
        result.setProperty("serverCpus", Integer.toString(serverCpus));
        result.setProperty("clientCpus", Integer.toString(CLIENT_CPUS));
        for (String side : new String[] { "server", "client" }) {
            for (String counter : new String[] { "UsageUs", "Throttled", "ThrottledUs", "PressureSomeUs", "PressureFullUs" }) {
                String key = side + counter;
                if (before.containsKey(key) && after.containsKey(key)) {
                    result.setProperty(key, delta(key));
                }
            }
        }
        guestBusy(result, "server", 0, serverCpus);
        guestBusy(result, "client", CLIENT_FIRST, CLIENT_CPUS);
        return result;
    }

    public void save(Path directory) throws IOException {
        if (after == null) {
            throw new IllegalStateException("Finish the CPU window before saving");
        }
        Files.createDirectories(directory);
        write(directory.resolve("cpu-before.properties"), before);
        write(directory.resolve("cpu-after.properties"), after);
    }

    private static void write(Path file, Properties snapshot) throws IOException {
        try (var out = Files.newOutputStream(file)) {
            snapshot.store(out, "JVM process CPU in ns, cgroup cpu.stat and pressure total in us, /proc/stat in ticks");
        }
    }

    private Properties snapshot(boolean opening) throws IOException {
        var p = new Properties();
        // Bracket process readings as closely as possible. Filesystem reads are outside those boundaries.
        if (opening) {
            systemCounters(p);
        }
        p.setProperty("instant", Instant.now().toString());
        p.setProperty("mono", Long.toString(System.nanoTime()));
        p.setProperty("serverNanos", cpu(server));
        p.setProperty("clientNanos", cpu(client));
        if (!opening) {
            systemCounters(p);
        }
        return p;
    }

    private static String cpu(ProcessHandle process) throws IOException {
        var duration = process.info().totalCpuDuration()
                .orElseThrow(() -> new IOException("No CPU duration for PID " + process.pid()));
        return Long.toString(duration.toNanos());
    }

    private void systemCounters(Properties p) throws IOException {
        var pid1 = proc.resolve("1");
        group(p, "server", pid1.resolve("root/sys/fs/cgroup"), pid1.resolve("status"),
                serverCpus == 1 ? "0" : "0-" + (serverCpus - 1));
        group(p, "client", clientGroup, proc.resolve("self/status"), "4-7");
        for (String line : Files.readAllLines(proc.resolve("stat"))) {
            if (line.startsWith("cpu") && Character.isDigit(line.charAt(3))) {
                p.setProperty(line.split("\\s+", 2)[0], line);
            }
        }
    }

    private static void group(Properties p, String side, Path group, Path status, String expected) throws IOException {
        String cpus = Files.readString(group.resolve("cpuset.cpus.effective")).strip();
        String affinity = Files.readAllLines(status).stream().filter(line -> line.startsWith("Cpus_allowed_list:"))
                .map(line -> line.substring(line.indexOf(':') + 1).strip()).findFirst()
                .orElseThrow(() -> new IOException("Missing CPU affinity for " + side));
        String max = Files.readString(group.resolve("cpu.max")).strip();
        if (!cpus.equals(expected) || !affinity.equals(expected) || !max.matches("max\\s+[0-9]+")) {
            throw new IOException("Expected " + side + " on " + expected + " with no quota, got cpuset "
                    + cpus + ", affinity " + affinity + ", cpu.max " + max);
        }
        p.setProperty(side + ".cpuset.cpus.effective", cpus);
        p.setProperty(side + ".Cpus_allowed_list", affinity);
        p.setProperty(side + ".cpu.max", max);
        String stat = Files.readString(group.resolve("cpu.stat"));
        p.setProperty(side + ".cpu.stat", stat);
        for (String line : stat.lines().toList()) {
            String[] entry = line.split("\\s+", 2);
            String key = switch (entry[0]) {
                case "usage_usec" -> "UsageUs";
                case "nr_throttled" -> "Throttled";
                case "throttled_usec" -> "ThrottledUs";
                default -> null;
            };
            if (key != null && entry.length == 2) {
                p.setProperty(side + key, entry[1]);
            }
        }
        for (String counter : new String[] { "UsageUs", "Throttled", "ThrottledUs" }) {
            number(p, side + counter);
        }
        Path pressure = group.resolve("cpu.pressure");
        if (Files.exists(pressure)) {
            String raw = Files.readString(pressure);
            p.setProperty(side + ".cpu.pressure", raw);
            for (String line : raw.lines().toList()) {
                String key = line.startsWith("some ") ? "PressureSomeUs" : "PressureFullUs";
                for (String token : line.split("\\s+")) {
                    if (token.startsWith("total=")) {
                        p.setProperty(side + key, token.substring(6));
                    }
                }
            }
        }
    }

    private static long number(Properties data, String key) throws IOException {
        try {
            return Long.parseLong(data.getProperty(key));
        } catch (NumberFormatException e) {
            throw new IOException("Missing or malformed CPU counter " + key, e);
        }
    }

    private String delta(String key) throws IOException {
        long diff = number(after, key) - number(before, key);
        if (diff < 0) {
            throw new IOException("CPU counter went backwards: " + key);
        }
        return Long.toString(diff);
    }

    // Guest-wide utilization includes other processes on each allowed vCPU. Guest time is already in user/nice.
    private void guestBusy(Properties result, String side, int first, int count) throws IOException {
        long busy = 0;
        long total = 0;
        for (int i = first; i < first + count; i++) {
            String key = "cpu" + i;
            String[] start = before.getProperty(key, "").split("\\s+");
            String[] end = after.getProperty(key, "").split("\\s+");
            if (start.length < 9 || end.length < 9) {
                throw new IOException("Missing guest CPU time for " + key);
            }
            for (int j = 1; j <= 8; j++) {
                long ticks = Long.parseLong(end[j]) - Long.parseLong(start[j]);
                total += ticks;
                // user, nice, system, irq and softirq. Exclude idle, iowait and steal.
                if (j <= 3 || j == 6 || j == 7) {
                    busy += ticks;
                }
            }
        }
        if (total > 0) {
            result.setProperty(side + "GuestBusyPct", String.format(Locale.ROOT, "%.3f", 100.0 * busy / total));
        }
    }
}
