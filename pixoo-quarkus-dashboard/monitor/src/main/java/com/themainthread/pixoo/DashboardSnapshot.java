package com.themainthread.pixoo;

import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalLong;

public record DashboardSnapshot(Readiness readiness, List<OptionalDouble> requestsPerSecond,
        OptionalLong errorsLastMinute) {
    public DashboardSnapshot {
        requestsPerSecond = List.copyOf(requestsPerSecond);
    }
}
