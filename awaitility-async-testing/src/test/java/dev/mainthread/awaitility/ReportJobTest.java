package dev.mainthread.awaitility;

import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import org.awaitility.core.ConditionTimeoutException;
import org.junit.jupiter.api.Test;

import dev.mainthread.awaitility.ScriptedReportEndpoint.StatusResponse;

class ReportJobTest {
    private static final StatusResponse PENDING = new StatusResponse(202, "PENDING");
    private static final StatusResponse READY = new StatusResponse(200, "Report ready");
    private static final StatusResponse ERROR = new StatusResponse(500, "Report storage unavailable");

    @Test
    void pendingThenSuccess() {
        var endpoint = new ScriptedReportEndpoint(PENDING, PENDING, READY);
        String jobId = endpoint.submit();

        int status = awaitReport(endpoint, jobId, Duration.ofSeconds(2));

        assertEquals(200, status);
        assertEquals(3, endpoint.reads());
    }

    @Test
    void pendingUntilTimeout() {
        var endpoint = new ScriptedReportEndpoint(PENDING);
        String jobId = endpoint.submit();

        var error = assertThrows(ConditionTimeoutException.class,
                () -> awaitReport(endpoint, jobId, Duration.ofMillis(500)));

        assertTrue(error.getMessage().contains("report-42 ready"), error.getMessage());
        assertTrue(error.getMessage().contains("expected <200> but was <202>"), error.getMessage());
        assertTrue(error.getMessage().contains("500 milliseconds"), error.getMessage());
    }

    @Test
    void unexpected500StopsPolling() {
        var endpoint = new ScriptedReportEndpoint(PENDING, ERROR, READY);
        String jobId = endpoint.submit();

        var error = assertThrows(IllegalStateException.class,
                () -> awaitReport(endpoint, jobId, Duration.ofSeconds(2)));

        assertEquals("GET /reports/report-42 returned HTTP 500: Report storage unavailable",
                error.getMessage());
        assertEquals(2, endpoint.reads());
    }

    private int awaitReport(ScriptedReportEndpoint endpoint, String jobId, Duration budget) {
        return await().alias(jobId + " ready")
                .pollDelay(Duration.ZERO)
                .pollInterval(Duration.ofMillis(50))
                .atMost(budget)
                .until(() -> {
                    StatusResponse response = endpoint.status(jobId);
                    if (response.code() != 202 && response.code() != 200) {
                        throw new IllegalStateException("GET /reports/" + jobId
                                + " returned HTTP " + response.code() + ": " + response.body());
                    }
                    return response.code();
                }, equalTo(200));
    }
}
