package com.themainthread.measure;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class TrafficTest {
    @Test
    void corpusStartsWithTheWalkthroughAndReplaysDeterministically() {
        var first = Traffic.examples();
        var replay = Traffic.examples();
        assertEquals(1024, first.size());
        assertEquals("""
                {"carrier":"SwiftShip","service":"STANDARD","priceCents":549,"deliveryDays":2}""",
                new String(first.getFirst().expected(), StandardCharsets.UTF_8));
        for (int i = 0; i < first.size(); i++) {
            var item = first.get(i);
            assertEquals("POST", item.request().method());
            assertEquals("/quotes", item.request().uri().getPath());
            assertTrue(item.request().bodyPublisher().isPresent());
            assertArrayEquals(item.expected(), replay.get(i).expected());
        }
    }

    @Test
    void percentilesUseNearestRankAndConvertNanosecondsToMilliseconds() {
        long[] times = { 250_000, 500_000, 600_000, 900_000, 1_300_000 };
        assertEquals(0.6, Traffic.Timings.percentile(times, 50));
        assertEquals(1.3, Traffic.Timings.percentile(times, 99));
        assertEquals(0.25, Traffic.Timings.percentile(times, 1));
    }
}
