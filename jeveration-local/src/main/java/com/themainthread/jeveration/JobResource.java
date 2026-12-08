package com.themainthread.jeveration;

import java.net.URI;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/jobs")
@Produces(MediaType.APPLICATION_JSON)
public class JobResource {
    private final JobQueue queue;

    public JobResource(JobQueue queue) {
        this.queue = queue;
    }

    @POST
    @Path("/render")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response render(@NotNull @Valid JobRequest.Render request) {
        return accept(request);
    }

    @POST
    @Path("/segment")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response segment(@NotNull @Valid JobRequest.Segment request) {
        return accept(request);
    }

    private Response accept(JobRequest request) {
        try {
            var job = queue.submit(request);
            return Response.accepted(job).location(URI.create("/jobs/" + job.id())).build();
        } catch (RejectedExecutionException full) {
            return Response.status(429).entity(new ErrorMessage("One job is running and one is waiting.")).build();
        }
    }

    @GET
    @Path("/{id}")
    public JobQueue.JobView status(@PathParam("id") UUID id) {
        return queue.status(id);
    }

    @GET
    @Path("/{id}/artifacts/{name}")
    @Produces({ "image/png", MediaType.APPLICATION_JSON })
    public Response artifact(@PathParam("id") UUID id, @PathParam("name") String name) {
        var file = queue.artifact(id, name);
        return Response.ok(file.bytes(), file.info().mediaType()).build();
    }

    record ErrorMessage(String error) {
    }
}
