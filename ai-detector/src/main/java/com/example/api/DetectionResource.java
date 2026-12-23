package com.example.api;

import java.util.Map;

import com.example.service.AnalysisService;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/api/detect")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class DetectionResource {
    private final AnalysisService service;

    public DetectionResource(AnalysisService service) {
        this.service = service;
    }

    public record Sample(String text) {
    }

    @POST
    public Response detect(Sample sample) {
        try {
            return Response.ok(service.analyze(sample == null ? null : sample.text())).build();
        } catch (IllegalArgumentException e) {
            return Response.status(400).entity(Map.of("error", e.getMessage())).build();
        } catch (IllegalStateException e) {
            return Response.status(503).entity(Map.of("error", e.getMessage())).build();
        }
    }
}
