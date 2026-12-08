package com.themainthread.tabc;

import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.quarkus.runtime.ImageMode;

@Path("/")
@Produces(MediaType.APPLICATION_JSON)
public class LabResource {
    private static final int ITERATIONS = 1_000_000;
    private final LabState state;

    LabResource(LabState state) {
        this.state = state;
    }

    @GET
    @Path("info")
    public Info info() {
        return new Info(System.getProperty("java.runtime.version"), System.getProperty("java.runtime.name"),
                System.getProperty("os.name"), System.getProperty("os.arch"), Runtime.getRuntime().availableProcessors(),
                state.startedAt(), state.instanceId(), ImageMode.current().isNativeImage() ? "native" : "jvm");
    }

    @GET
    @Path("counter")
    public Counter counter() {
        return new Counter(state.count());
    }

    @POST
    @Path("counter")
    public Counter increment() {
        return new Counter(state.increment());
    }

    @GET
    @Path("compute")
    public Computation compute() {
        // FNV-1a over the same repeating byte sequence on every runtime.
        int hash = 0x811c9dc5;
        for (int i = 0; i < ITERATIONS; i++) {
            hash = (hash ^ (i & 0xff)) * 0x01000193;
        }
        return new Computation(ITERATIONS, HexFormat.of().toHexDigits(hash));
    }

    public record Info(String javaVersion, String runtimeName, String osName, String osArch, int availableProcessors,
            Instant startedAt, UUID instanceId, String packaging) {
    }

    public record Counter(long value) {
    }

    public record Computation(int iterations, String checksum) {
    }
}
