package com.newyear.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

class GreetingSchedulerServiceTest {
    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    @Test
    void sameDateDifferentMidnights() {
        Instant now = Instant.parse("2026-12-31T14:59:59Z");
        assertEquals(Instant.parse("2026-12-31T15:00:00Z"), GreetingSchedulerService.nextNewYear(now, TOKYO));
        assertEquals(Instant.parse("2027-01-01T05:00:00Z"), GreetingSchedulerService.nextNewYear(now, NEW_YORK));
    }

    @Test
    void tokyoIsAlreadyInJanuaryWhenNewYorkIsInDecember() {
        Instant now = Instant.parse("2026-12-31T16:00:00Z");
        assertEquals(Instant.parse("2027-12-31T15:00:00Z"), GreetingSchedulerService.nextNewYear(now, TOKYO));
        assertEquals(Instant.parse("2027-01-01T05:00:00Z"), GreetingSchedulerService.nextNewYear(now, NEW_YORK));
    }

    @Test
    void exactlyAtMidnightChooseNextYear() {
        Instant now = Instant.parse("2027-01-01T05:00:00Z");
        assertEquals(Instant.parse("2028-01-01T05:00:00Z"), GreetingSchedulerService.nextNewYear(now, NEW_YORK));
    }
}
