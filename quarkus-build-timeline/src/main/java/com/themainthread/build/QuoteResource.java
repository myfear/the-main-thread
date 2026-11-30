package com.themainthread.build;

import java.math.BigDecimal;

import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

@Path("/quotes")
@Produces(MediaType.APPLICATION_JSON)
public class QuoteResource {
    private final QuoteService service;

    public QuoteResource(QuoteService service) {
        this.service = service;
    }

    @GET
    public ShippingQuote quote(@QueryParam("subtotal") BigDecimal subtotal,
            @QueryParam("express") @DefaultValue("false") boolean express) {
        return service.quote(subtotal, express);
    }
}
