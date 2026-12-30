package com.newyear.resource;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import com.newyear.dto.GreetingRequest;
import com.newyear.entity.ScheduledGreeting;
import com.newyear.service.GreetingSchedulerService;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/api/greetings")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class GreetingResource {
    private final GreetingSchedulerService scheduler;

    public GreetingResource(GreetingSchedulerService scheduler) {
        this.scheduler = scheduler;
    }

    @POST
    public Response scheduleGreeting(GreetingRequest request) {
        if (request == null || request.senderName == null || request.senderName.isBlank()
                || request.recipientName == null || request.recipientName.isBlank()
                || request.recipientTimezone == null || request.recipientTimezone.isBlank()) {
            return badRequest("senderName, recipientName and recipientTimezone are required");
        }
        if (request.testMode && (request.testDelaySeconds < 1 || request.testDelaySeconds > 300)) {
            return badRequest("testDelaySeconds must be between 1 and 300");
        }
        ZoneId zone;
        try {
            zone = ZoneId.of(request.recipientTimezone);
        } catch (DateTimeException e) {
            return badRequest("Unknown recipientTimezone");
        }
        ScheduledGreeting greeting = scheduler.scheduleGreeting(request, zone);
        return Response.status(Response.Status.CREATED).entity(greeting).build();
    }

    private static Response badRequest(String message) {
        return Response.status(Response.Status.BAD_REQUEST).entity(Map.of("error", message)).build();
    }

    @GET
    public List<ScheduledGreeting> listGreetings() {
        return ScheduledGreeting.listAll();
    }
}
