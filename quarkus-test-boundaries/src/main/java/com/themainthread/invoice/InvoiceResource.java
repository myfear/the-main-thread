package com.themainthread.invoice;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/invoices")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class InvoiceResource {

    private final InvoiceService service;

    public InvoiceResource(InvoiceService service) {
        this.service = service;
    }

    @POST
    public Response create(@NotNull @Valid InvoiceDraft draft) {
        return Response.status(Response.Status.CREATED).entity(service.create(draft)).build();
    }
}
