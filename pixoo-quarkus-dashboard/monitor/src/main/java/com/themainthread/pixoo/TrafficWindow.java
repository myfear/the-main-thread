package com.themainthread.pixoo;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.Set;

final class TrafficWindow {
    private static final long MINUTE = Duration.ofMinutes(1).toNanos();
    private final ArrayDeque<OptionalDouble> rates = new ArrayDeque<>();
    private final ArrayDeque<Errors> errors = new ArrayDeque<>();
    private final Set<Map<String, String>> knownSeries = new HashSet<>();
    private HttpCounters previous;
    private long lastScrape;

    private record Errors(long time, long count) {
    }

    DashboardSnapshot missing(Readiness readiness) {
        return snapshot(readiness, OptionalDouble.empty(), OptionalLong.empty());
    }

    DashboardSnapshot update(Readiness readiness, HttpCounters current, long now) {
        while (!errors.isEmpty() && now - errors.getFirst().time() >= MINUTE) {
            errors.removeFirst();
        }
        long elapsed = now - lastScrape;
        boolean restarted = previous != null && !current.processStart().equals(previous.processStart());
        if (previous == null || restarted || elapsed <= 0 || elapsed > MINUTE) {
            previous = current;
            lastScrape = now;
            knownSeries.clear();
            knownSeries.addAll(current.series().keySet());
            return snapshot(readiness, OptionalDouble.empty(), OptionalLong.empty());
        }

        long requests = 0;
        long failures = 0;
        for (var entry : current.series().entrySet()) {
            Map<String, String> labels = entry.getKey();
            Long before = previous.series().get(labels);
            long count = entry.getValue();
            // A new series starts at zero. A returning series needs a fresh baseline.
            long increase = 0;
            if (before != null) {
                increase = count >= before ? count - before : count;
            } else if (!knownSeries.contains(labels)) {
                increase = count;
            }
            requests += increase;
            if (labels.getOrDefault("status", "").startsWith("5")) {
                failures += increase;
            }
        }
        knownSeries.addAll(current.series().keySet());
        if (failures > 0) {
            errors.addLast(new Errors(now, failures));
        }
        previous = current;
        lastScrape = now;
        long recentFailures = errors.stream().mapToLong(Errors::count).sum();
        return snapshot(readiness, OptionalDouble.of(requests / (elapsed / 1_000_000_000.0)),
                OptionalLong.of(recentFailures));
    }

    private DashboardSnapshot snapshot(Readiness readiness, OptionalDouble rate, OptionalLong failures) {
        if (rates.size() == 64) {
            rates.removeFirst();
        }
        rates.addLast(rate);
        return new DashboardSnapshot(readiness, List.copyOf(rates), failures);
    }
}
