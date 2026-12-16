package com.themainthread.measure;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.locks.LockSupport;

import com.themainthread.quote.Pricing;
import com.themainthread.quote.Quote;
import com.themainthread.quote.QuoteRequest;

/** One separate client JVM, a repeatable corpus and a bounded number of outstanding requests. */
final class Traffic implements AutoCloseable {
    private static final URI ENDPOINT = URI.create("http://127.0.0.1:8080/quotes");
    private static final int WORKERS = 16;
    private final ExecutorService workers = Executors.newFixedThreadPool(WORKERS);
    private static final long SECOND = 1_000_000_000L;
    private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(2)).build();
    private final List<Example> corpus = examples();

    record Example(HttpRequest request, byte[] payload, byte[] expected) {
        void check(HttpResponse<byte[]> response) {
            if (response.statusCode() != 200 || !Arrays.equals(response.body(), expected)) {
                throw new IllegalStateException("Expected " + new String(expected, StandardCharsets.UTF_8)
                        + ", got " + response.statusCode() + " " + new String(response.body(), StandardCharsets.UTF_8));
            }
        }
    }

    private static HttpRequest post(String json) {
        return HttpRequest.newBuilder(ENDPOINT).header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(5)).POST(HttpRequest.BodyPublishers.ofString(json)).build();
    }

    static List<Example> examples() {
        var random = new Random(7536687);
        var reference = new Pricing("scan");
        var cases = new ArrayList<Example>();
        for (int i = 0; i < 1024; i++) {
            var input = i == 0 ? new QuoteRequest("80331", 1800, 2)
                    : new QuoteRequest(String.format(Locale.ROOT, "%05d", random.nextInt(100000)),
                            random.nextInt(1, 20001), random.nextInt(1, 6));
            Quote quote = reference.quote(input).orElseThrow();
            String body = """
                    {"postalCode":"%s","weightGrams":%d,"maxDeliveryDays":%d}"""
                    .formatted(input.postalCode(), input.weightGrams(), input.maxDeliveryDays());
            String answer = """
                    {"carrier":"%s","service":"%s","priceCents":%d,"deliveryDays":%d}"""
                    .formatted(quote.carrier(), quote.service(), quote.priceCents(), quote.deliveryDays());
            cases.add(new Example(post(body), body.getBytes(StandardCharsets.UTF_8), answer.getBytes(StandardCharsets.UTF_8)));
        }
        return cases;
    }

    void ready(Process server) throws Exception {
        ready(server.toHandle());
    }

    void ready(ProcessHandle server) throws Exception {
        for (int i = 0; i < 150 && server.isAlive(); i++) {
            try {
                Example first = corpus.getFirst();
                first.check(client.send(first.request(), HttpResponse.BodyHandlers.ofByteArray()));
                return;
            } catch (java.net.ConnectException e) {
                Thread.sleep(200);
            }
        }
        throw new IOException("Server did not start. Check its server.log.");
    }

    void verify() throws Exception {
        for (var item : corpus) {
            item.check(client.send(item.request(), HttpResponse.BodyHandlers.ofByteArray()));
        }
        for (int weight : new int[] { 0, 20001 }) {
            var request = post("""
                    {"postalCode":"80331","weightGrams":%d,"maxDeliveryDays":2}""".formatted(weight));
            var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != (weight == 0 ? 400 : 404) || response.body().length != 0) {
                throw new IOException("Unexpected error response for weight " + weight + ": " + response.statusCode());
            }
        }
    }

    // Closed loop only for estimating a sustainable rate. Reported runs use scheduled arrivals.
    int pilot(int seconds) throws Exception {
        long end = System.nanoTime() + seconds * SECOND;
        var tasks = new ArrayList<Future<Integer>>();
        for (int i = 0; i < WORKERS; i++) {
            tasks.add(workers.submit(() -> {
                int sent = 0;
                while (System.nanoTime() < end) {
                    var item = corpus.get(sent++ % corpus.size());
                    item.check(client.send(item.request(), HttpResponse.BodyHandlers.ofByteArray()));
                }
                return sent;
            }));
        }
        int total = 0;
        for (var task : tasks) {
            total += task.get();
        }
        return total / seconds;
    }

    record Timings(long[] latency, long[] lag) {
        static double percentile(long[] sorted, int percentile) {
            return sorted[(int) Math.ceil(sorted.length * percentile / 100.0) - 1] / 1_000_000.0;
        }
    }

    Timings send(int rate, int seconds) throws Exception {
        int count = Math.multiplyExact(rate, seconds);
        var latency = new long[count];
        var lag = new long[count];
        var tasks = new ArrayList<Future<?>>();
        long origin = System.nanoTime();
        for (int worker = 0; worker < WORKERS; worker++) {
            int offset = worker;
            tasks.add(workers.submit(() -> {
                for (int i = offset; i < count; i += WORKERS) {
                    long due = origin + i * SECOND / rate;
                    long wait;
                    while ((wait = due - System.nanoTime()) > 0) {
                        LockSupport.parkNanos(wait);
                    }
                    var item = corpus.get(i % corpus.size());
                    lag[i] = System.nanoTime() - due;
                    if (lag[i] > SECOND) {
                        throw new IOException("Client is over one second behind schedule");
                    }
                    var response = client.send(item.request(), HttpResponse.BodyHandlers.ofByteArray());
                    latency[i] = System.nanoTime() - due;
                    item.check(response);
                }
                return null;
            }));
        }
        for (var task : tasks) {
            task.get();
        }
        return new Timings(latency, lag);
    }

    @Override
    public void close() {
        workers.close();
        client.close();
    }
}
