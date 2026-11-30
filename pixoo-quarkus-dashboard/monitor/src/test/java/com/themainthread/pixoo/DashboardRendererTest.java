package com.themainthread.pixoo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

class DashboardRendererTest {
    @Test
    void alignsRecentSamplesToTheRightAndLeavesGapsForMissingReadings() {
        DashboardSnapshot snapshot = new DashboardSnapshot(Readiness.READY,
                List.of(OptionalDouble.of(0), OptionalDouble.empty(), OptionalDouble.of(2)), OptionalLong.of(0));
        BufferedImage frame = DashboardRenderer.render(snapshot);

        assertEquals(64, frame.getWidth());
        assertEquals(64, frame.getHeight());
        assertNotEquals(Color.BLACK.getRGB(), frame.getRGB(61, 46)); // A real zero.
        assertEquals(Color.BLACK.getRGB(), frame.getRGB(62, 46));    // A missing sample.
        assertEquals(frame.getRGB(61, 46), frame.getRGB(63, 44));    // Two requests per second.
    }

    @Test
    void missingAndZeroErrorsHaveDifferentReadouts() {
        BufferedImage zero = DashboardRenderer.render(new DashboardSnapshot(Readiness.READY, List.of(),
                OptionalLong.of(0)));
        BufferedImage unknown = DashboardRenderer.render(new DashboardSnapshot(Readiness.READY, List.of(),
                OptionalLong.empty()));

        int[] zeroReadout = zero.getRGB(32, 53, 30, 10, null, 0, 30);
        int[] unknownReadout = unknown.getRGB(32, 53, 30, 10, null, 0, 30);
        assertFalse(Arrays.equals(zeroReadout, unknownReadout));
    }
}
