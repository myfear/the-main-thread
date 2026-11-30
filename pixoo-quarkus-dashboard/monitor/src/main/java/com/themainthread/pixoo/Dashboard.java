package com.themainthread.pixoo;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.OptionalLong;
import java.util.concurrent.Callable;

import javax.imageio.ImageIO;

import org.jboss.logging.Logger;

import io.github.glaforge.jixoo.api.PixooClient;
import io.github.glaforge.jixoo.api.PixooResponse;
import io.github.glaforge.jixoo.api.exception.PixooException;
import io.github.glaforge.jixoo.model.PixooFrame;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(name = "pixoo-monitor", mixinStandardHelpOptions = true, version = "1.0",
        description = "Show Quarkus readiness, traffic and recent server errors on a 64x64 dashboard.")
public final class Dashboard implements Callable<Integer> {
    private static final Logger LOG = Logger.getLogger(Dashboard.class);
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(2);

    @Option(names = "--app", defaultValue = "http://localhost:8080",
            description = "Application or management base URL (default: ${DEFAULT-VALUE}).")
    URI app;

    @Option(names = "--route", defaultValue = "/orders",
            description = "Business route prefix to count (default: ${DEFAULT-VALUE}).")
    String route;

    @Option(names = "--png", defaultValue = "target/dashboard.png",
            description = "Write the latest 64x64 PNG here (default: ${DEFAULT-VALUE}).")
    Path png;

    @Option(names = "--pixoo", paramLabel = "HOST", description = "Also send frames to this Pixoo 64 on the LAN.")
    String pixoo;

    @Option(names = "--samples", defaultValue = "0", description = "Stop after N samples (0 runs continuously).")
    int samples;

    public static void main(String[] args) {
        System.exit(new CommandLine(new Dashboard()).execute(args));
    }

    @Override
    public Integer call() throws IOException, InterruptedException {
        if (samples < 0) {
            throw new IllegalArgumentException("Sample count must be zero or positive");
        }
        Path output = png.toAbsolutePath();
        Files.createDirectories(output.getParent());
        try (var monitor = new DashboardMonitor(app, route);
                PixooClient display = pixoo == null ? null : PixooClient.builder()
                        .ipAddress(pixoo).autoSwitchToCustomChannel(false)
                        .connectTimeout(Duration.ofSeconds(2)).requestTimeout(Duration.ofSeconds(3)).build()) {
            LOG.infof("Monitoring %s for %s. Preview: %s", app, route, output);
            Readiness previousState = null;
            OptionalLong previousErrors = OptionalLong.empty();
            boolean displayOnline = false;
            for (long count = 1; ; count++) {
                long started = System.nanoTime();
                DashboardSnapshot snapshot = monitor.poll();
                BufferedImage frame = DashboardRenderer.render(snapshot);
                writePng(frame, output);
                if (snapshot.readiness() != previousState || !snapshot.errorsLastMinute().equals(previousErrors)) {
                    previousState = snapshot.readiness();
                    previousErrors = snapshot.errorsLastMinute();
                    LOG.infof("%s   5xx/1m %s", previousState,
                            previousErrors.isPresent() ? Long.toString(previousErrors.getAsLong()) : "--");
                }
                if (display != null) {
                    try {
                        PixooResponse response = display.sendFrame(PixooFrame.fromImage(frame, 10000));
                        if (!response.isSuccess()) {
                            throw new PixooException("Device rejected frame: " + response);
                        }
                        if (!displayOnline) {
                            LOG.infof("Frame accepted by Pixoo at %s", pixoo);
                        }
                        displayOnline = true;
                    } catch (PixooException e) {
                        if (displayOnline || count == 1) {
                            LOG.warnf("Pixoo at %s unavailable: %s. Keeping PNG preview active.", pixoo, e.getMessage());
                        }
                        displayOnline = false;
                    }
                }
                if (count == samples) {
                    return display == null || displayOnline ? 0 : 1;
                }
                long remaining = POLL_INTERVAL.toNanos() - (System.nanoTime() - started);
                if (remaining > 0) {
                    Thread.sleep(Duration.ofNanos(remaining));
                }
            }
        }
    }

    private static void writePng(BufferedImage frame, Path output) throws IOException {
        Path temporary = Files.createTempFile(output.getParent(), ".dashboard-", ".png");
        try {
            ImageIO.write(frame, "png", temporary.toFile());
            try {
                Files.move(temporary, output, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, output, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
