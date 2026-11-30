package com.themainthread.pixoo.orders;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/orders")
@Produces(MediaType.TEXT_PLAIN)
public class OrderResource {
    private final OrdersConfig config;

    public OrderResource(OrdersConfig config) {
        this.config = config;
    }

    @GET
    public Response orders() {
        if (!config.acceptingTraffic()) {
            return Response.status(Response.Status.SERVICE_UNAVAILABLE).entity("Orders paused\n").build();
        }
        return Response.ok("Orders available\n").build();
    }

    @GET
    @Path("/failing")
    public Response failing() {
        return Response.status(Response.Status.SERVICE_UNAVAILABLE).entity("Simulated order failure\n").build();
    }
}
