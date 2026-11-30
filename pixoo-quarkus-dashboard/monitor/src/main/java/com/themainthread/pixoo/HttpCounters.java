package com.themainthread.pixoo;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

record HttpCounters(Map<Map<String, String>, Long> series, OptionalDouble processStart) {
    private static final String COUNT = "http_server_requests_seconds_count";
    private static final String START = "process_start_time_seconds ";
    private static final Pattern LABEL = Pattern.compile(
            "\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*=\\s*\"((?:[^\"\\\\]|\\\\[\\\\\"n])*)\"\\s*(?:,|$)");

    static HttpCounters parse(String exposition, String routePrefix) throws IOException {
        Map<Map<String, String>, Long> counters = new HashMap<>();
        OptionalDouble processStart = OptionalDouble.empty();
        boolean recognized = false;
        for (String line : exposition.lines().toList()) {
            if (line.startsWith("# TYPE ") || line.startsWith("# HELP ")) {
                recognized = true;
            } else if (line.startsWith(START)) {
                try {
                    processStart = OptionalDouble.of(Double.parseDouble(firstToken(line.substring(START.length()))));
                } catch (NumberFormatException ex) {
                    throw new IOException("Invalid process start time", ex);
                }
            } else if (line.startsWith(COUNT + "{")) {
                recognized = true;
                int end = line.lastIndexOf('}');
                if (end < COUNT.length() + 1) {
                    throw new IOException("Unclosed labels in HTTP request count");
                }
                Map<String, String> labels = parseLabels(line.substring(COUNT.length() + 1, end));
                String route = labels.getOrDefault("uri", "");
                if (route.equals(routePrefix) || route.startsWith(routePrefix.equals("/") ? "/" : routePrefix + "/")) {
                    try {
                        long count = new BigDecimal(firstToken(line.substring(end + 1))).longValueExact();
                        if (count < 0 || counters.put(labels, count) != null) {
                            throw new IOException("Invalid or duplicate HTTP request count");
                        }
                    } catch (NumberFormatException | ArithmeticException ex) {
                        throw new IOException("Invalid HTTP request count", ex);
                    }
                }
            }
        }
        if (!recognized) {
            throw new IOException("Response contains no Prometheus metric metadata or HTTP counters");
        }
        return new HttpCounters(counters, processStart);
    }

    private static Map<String, String> parseLabels(String raw) throws IOException {
        Map<String, String> result = new HashMap<>();
        Matcher matcher = LABEL.matcher(raw);
        int end = 0;
        while (end < raw.length()) {
            matcher.region(end, raw.length());
            if (!matcher.lookingAt()) {
                throw new IOException("Invalid Prometheus label");
            }
            // Keep escaped values in the series key. The URI prefix and HTTP status need no decoding.
            if (result.put(matcher.group(1), matcher.group(2)) != null) {
                throw new IOException("Duplicate Prometheus label");
            }
            end = matcher.end();
        }
        return result;
    }

    private static String firstToken(String valueAndTimestamp) {
        return valueAndTimestamp.strip().split("\\s+", 2)[0];
    }
}
