package com.example;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Path("/stats")
public class StatsResource {
    private final CanvasHub hub;
    private final Lab lab;

    StatsResource(CanvasHub hub, Lab lab) {
        this.hub = hub;
        this.lab = lab;
    }

    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String stats() {
        return hub.counts() + "\ncapture=" + lab.status() + "\n";
    }
}
