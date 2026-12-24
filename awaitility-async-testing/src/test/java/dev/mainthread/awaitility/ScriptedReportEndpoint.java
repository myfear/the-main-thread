package dev.mainthread.awaitility;

import java.util.List;

final class ScriptedReportEndpoint {
    record StatusResponse(int code, String body) {
    }

    private static final String JOB_ID = "report-42";
    private final List<StatusResponse> responses;
    private boolean submitted;
    private int reads;

    ScriptedReportEndpoint(StatusResponse... responses) {
        this.responses = List.of(responses);
        if (this.responses.isEmpty()) {
            throw new IllegalArgumentException("At least one response is required");
        }
    }

    synchronized String submit() {
        if (submitted) {
            throw new IllegalStateException("A job has already been submitted");
        }
        submitted = true;
        return JOB_ID;
    }

    synchronized StatusResponse status(String jobId) {
        if (!submitted || !JOB_ID.equals(jobId)) {
            return new StatusResponse(404, "Unknown job");
        }
        int index = Math.min(reads, responses.size() - 1);
        reads++;
        return responses.get(index);
    }

    synchronized int reads() {
        return reads;
    }
}
