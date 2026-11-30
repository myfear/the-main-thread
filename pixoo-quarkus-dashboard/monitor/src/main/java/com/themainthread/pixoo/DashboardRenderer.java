package com.themainthread.pixoo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.OptionalLong;

public final class DashboardRenderer {
    private static final int SIZE = 64;
    private static final int BASELINE = 46;
    private static final int MAX_GRAPH_RATE = 20;

    private static final Color PAPER = new Color(0xf5f3e9);
    private static final Color MUTED = new Color(0xafaebf);
    private static final Color GRID = new Color(0x302d42);
    private static final Color TRAFFIC = new Color(0xa6a2ff);
    private static final Color TRAFFIC_FILL = new Color(0x3a3478);
    private static final Color GREEN = new Color(0x74e4a6);
    private static final Color AMBER = new Color(0xf4be66);
    private static final Color RED = new Color(0xff7683);

    private DashboardRenderer() {
    }

    public static BufferedImage render(DashboardSnapshot snapshot) {
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D pen = image.createGraphics();
        try {
            drawReadiness(pen, snapshot.readiness());
            drawTraffic(pen, snapshot.requestsPerSecond());
            drawErrors(pen, snapshot.errorsLastMinute());
        } finally {
            pen.dispose();
        }
        return image;
    }

    private static void drawReadiness(Graphics2D pen, Readiness readiness) {
        Color color = switch (readiness) {
            case READY -> GREEN;
            case DOWN -> RED;
            case STALE -> AMBER;
        };
        String icon = switch (readiness) {
            case READY -> "00001 00011 10110 11100 01000";
            case DOWN -> "10001 01010 00100 01010 10001";
            case STALE -> "11111 01010 00100 01010 11111";
        };
        pen.setColor(color);
        PixelFont.drawBitmap(pen, icon, 2, 3, 2);
        PixelFont.draw(pen, readiness.name(), 17, 3, 2);
    }

    private static void drawTraffic(Graphics2D pen, List<OptionalDouble> history) {
        pen.setColor(MUTED);
        PixelFont.draw(pen, "REQ/S", 2, 18, 1);
        pen.setColor(PAPER);
        String rate = "--";
        if (!history.isEmpty() && history.getLast().isPresent()) {
            double value = history.getLast().getAsDouble();
            rate = value > 9999 ? "9999+" : String.format(Locale.ROOT, "%.1f", value);
        }
        PixelFont.drawNumberRight(pen, rate, SIZE - 2, 18, 1);

        pen.setColor(GRID);
        for (int x = 0; x < SIZE; x += 4) {
            pen.fillRect(x, BASELINE - 10, 1, 1);
            pen.fillRect(x, BASELINE - MAX_GRAPH_RATE, 1, 1);
        }

        // One column per poll. Leave a gap for missing data; zero has a lit baseline pixel.
        int columns = Math.min(history.size(), SIZE);
        for (int offset = 0; offset < columns; offset++) {
            OptionalDouble sample = history.get(history.size() - columns + offset);
            if (sample.isEmpty()) {
                continue;
            }
            int x = SIZE - columns + offset;
            double value = sample.getAsDouble();
            int height = (int) Math.ceil(Math.min(value, MAX_GRAPH_RATE));
            pen.setColor(TRAFFIC_FILL);
            pen.fillRect(x, BASELINE - height, 1, height + 1);
            pen.setColor(value > MAX_GRAPH_RATE ? PAPER : TRAFFIC);
            pen.fillRect(x, BASELINE - height, 1, 1);
        }
    }

    private static void drawErrors(Graphics2D pen, OptionalLong errors) {
        pen.setColor(GRID);
        pen.fillRect(2, 50, SIZE - 4, 1);
        pen.setColor(MUTED);
        PixelFont.draw(pen, "5XX/1M", 2, 56, 1);
        String count = "--";
        if (errors.isPresent()) {
            long value = errors.getAsLong();
            count = value > 999 ? "999+" : Long.toString(value);
            pen.setColor(value > 0 ? RED : PAPER);
        }
        PixelFont.drawNumberRight(pen, count, SIZE - 2, 53, 2);
    }
}
