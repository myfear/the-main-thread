package com.themainthread.pixoo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.OptionalDouble;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

class TrafficWindowTest {
    private static final String ORDER = "http_server_requests_seconds_count{method=\"GET\",uri=\"/orders\",status=\"200\"} ";
    private static final String FAIL = "http_server_requests_seconds_count{uri=\"/orders/failing\",status=\"503\"} ";
    private static final String HEADER = "# TYPE http_server_requests_seconds summary\n";
    private final TrafficWindow window = new TrafficWindow();

    @Test
    void filtersByRouteAndNormalizesLabelsBeforeCountingNewErrors() throws IOException {
        assertTrue(scrape(0, ORDER + "15").errorsLastMinute().isEmpty());
        var sample = scrape(2, """
                http_server_requests_seconds_count{status="200",uri="/orders",method="GET"} 18.0
                http_server_requests_seconds_count{uri="/orders/failing",status="503"} 3
                http_server_requests_seconds_count{uri="/orders-archive",status="500"} 10
                http_server_requests_seconds_count{uri="/q/health/ready",status="200"} 20
                """);
        assertEquals(OptionalDouble.of(3), sample.requestsPerSecond().getLast());
        assertEquals(OptionalLong.of(3), sample.errorsLastMinute());
        assertEquals(OptionalLong.of(3), scrape(61, ORDER + "18\n" + FAIL + "3").errorsLastMinute());
        assertEquals(OptionalLong.of(0), scrape(62, ORDER + "18\n" + FAIL + "3").errorsLastMinute());
    }

    @Test
    void handlesEscapedAndTemplatedLabelsAndOptionalTimestamp() throws IOException {
        var counters = HttpCounters.parse("""
                http_server_requests_seconds_count{uri="/orders/{id}",extra="a,b}c\\"d\\\\e\\nf",status="503",} 3e1 244
                """, "/orders");
        assertEquals(1, counters.series().size());
        assertEquals(30L, counters.series().values().iterator().next());
        assertThrows(IOException.class, () -> HttpCounters.parse(ORDER + "NaN", "/orders"));
        assertThrows(IOException.class, () -> HttpCounters.parse("<html>Oops</html>", "/orders"));
    }

    @Test
    void toleratesMissingAndResetSeriesWithoutCountingTheirLifetimeTotalsAgain() throws IOException {
        scrape(0, ORDER + "12\n" + FAIL + "17");
        assertEquals(OptionalDouble.of(1), scrape(2, ORDER + "14").requestsPerSecond().getLast());
        assertEquals(OptionalLong.of(0), scrape(4, ORDER + "14\n" + FAIL + "17").errorsLastMinute());
        var reset = scrape(6, ORDER + "16\n" + FAIL + "2");
        assertEquals(OptionalDouble.of(2), reset.requestsPerSecond().getLast());
        assertEquals(OptionalLong.of(2), reset.errorsLastMinute());
    }

    @Test
    void showsGapsForUnavailableMetricsAndRebaselinesAfterLongOutageOrRestart() throws IOException {
        scrape(0, ORDER + "20");
        var outage = window.missing(Readiness.READY);
        assertEquals(Readiness.READY, outage.readiness());
        assertTrue(outage.requestsPerSecond().getLast().isEmpty());
        assertTrue(outage.errorsLastMinute().isEmpty());
        assertTrue(scrape(70, ORDER + "30").requestsPerSecond().getLast().isEmpty());
        assertEquals(OptionalDouble.of(2), scrape(72, ORDER + "34").requestsPerSecond().getLast());
        var restarted = scrape(74, "process_start_time_seconds 1234.5\n" + ORDER + "78");
        assertTrue(restarted.requestsPerSecond().getLast().isEmpty());
    }

    private DashboardSnapshot scrape(long seconds, String counters) throws IOException {
        return window.update(Readiness.READY, HttpCounters.parse(HEADER + counters, "/orders"),
                Duration.ofSeconds(seconds).toNanos());
    }
}
