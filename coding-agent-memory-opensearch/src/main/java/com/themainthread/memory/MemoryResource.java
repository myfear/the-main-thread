package com.themainthread.memory;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;
import org.opensearch.client.opensearch._types.OpenSearchException;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/memory")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class MemoryResource {

    private static final Logger LOG = Logger.getLogger(MemoryResource.class);

    private final MemoryService memory;

    MemoryResource(MemoryService memory) {
        this.memory = memory;
    }

    @GET
    @Path("/ready")
    public Map<String, String> ready() {
        return Map.of("status", "ready");
    }

    @POST
    @Path("/capture")
    public Map<String, String> capture(CaptureRequest request) throws IOException {
        if (request == null) {
            throw new BadRequestException("Capture request required");
        }
        return Map.of("status", memory.capture(request.sessionId(), request.stage(), request.text()));
    }

    @POST
    @Path("/recall")
    public List<OpenSearchMemory.HitNote> recall(RecallRequest request) throws IOException {
        if (request == null) {
            throw new BadRequestException("Recall request required");
        }
        return memory.recall(request.mode(), request.query());
    }

    @DELETE
    @Path("/{id}")
    public void forget(@PathParam("id") String id) throws IOException {
        memory.forget(id);
    }

    @ServerExceptionMapper
    Response searchFailure(OpenSearchException e) {
        LOG.warnf("OpenSearch HTTP %d (%s)", e.status(), e.error().type());
        return unavailable();
    }

    @ServerExceptionMapper
    Response transportFailure(IOException e) {
        LOG.warnf("OpenSearch transport failure (%s)", e.getClass().getSimpleName());
        return unavailable();
    }

    private Response unavailable() {
        return Response.status(Response.Status.SERVICE_UNAVAILABLE)
                .entity(Map.of("error", "Memory store unavailable")).build();
    }

    public record CaptureRequest(String sessionId, String stage, String text) {
    }

    public record RecallRequest(String mode, String query) {
    }
}
