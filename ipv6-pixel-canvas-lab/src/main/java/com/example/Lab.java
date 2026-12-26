package com.example;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

import org.jboss.logging.Logger;

import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;

@Singleton
final class Lab {
    private static final Logger LOG = Logger.getLogger(Lab.class);
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor();
    private final CanvasState canvas;
    private final CanvasHub hub;
    private final LabConfig config;
    private volatile String status = "off";
    private Thread reader;

    Lab(CanvasState canvas, CanvasHub hub, LabConfig config) {
        this.canvas = canvas;
        this.hub = hub;
        this.config = config;
    }

    void start(@Observes StartupEvent event) {
        clock.scheduleWithFixedDelay(hub::tick, 100, 100, TimeUnit.MILLISECONDS);
        if (config.capture() != LabConfig.Mode.OFF) {
            reader = Thread.ofPlatform().daemon().name("lo0-reader").start(this::capture);
        }
    }

    private void capture() {
        try {
            var source = config.capture() == LabConfig.Mode.PIPE
                    ? PacketSource.pipe(System.in) : new LoopbackCapture();
            status = config.capture() == LabConfig.Mode.PIPE ? "pipe" : "direct";
            source.read(canvas::receive);
            status = "ended";
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError error) {
            status = "failed";
            LOG.error("Capture failed. Check lo0, the pcap header and BPF access.", error);
        }
    }

    String status() {
        return status;
    }

    void stop(@Observes ShutdownEvent event) throws InterruptedException {
        clock.shutdownNow();
        if (reader != null) {
            reader.interrupt();
            reader.join(500);
        }
    }
}
