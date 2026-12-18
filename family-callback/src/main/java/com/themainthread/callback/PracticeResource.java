package com.themainthread.callback;

import java.time.Instant;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.jboss.resteasy.reactive.RestResponse;

@Path("/api/practice")
public class PracticeResource {
    public record Snapshot(long epochSecond, int periodSeconds, String code) {
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public RestResponse<Snapshot> practice() {
        Instant now = Instant.now();
        Snapshot sample = new Snapshot(now.getEpochSecond(), PracticeCode.PERIOD_SECONDS, PracticeCode.at(now));
        return RestResponse.ResponseBuilder.ok(sample).header("Cache-Control", "no-store").build();
    }
}
