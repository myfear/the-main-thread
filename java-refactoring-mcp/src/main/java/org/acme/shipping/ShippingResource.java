package org.acme.shipping;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

@Path("/shipping")
@Produces(MediaType.APPLICATION_JSON)
public class ShippingResource {

    private final ShippingQuoteService quotes;
    private final ReflectiveQuoteAdapter legacy;

    public ShippingResource(ShippingQuoteService quotes, ReflectiveQuoteAdapter legacy) {
        this.quotes = quotes;
        this.legacy = legacy;
    }

    @GET
    @Path("/quote")
    public QuoteResponse quote(@QueryParam("grams") int grams, @QueryParam("zone") int zone) {
        return response("standard", quotes.quote(new Shipment(grams, zone)));
    }

    @GET
    @Path("/quote/express")
    public QuoteResponse express(@QueryParam("grams") int grams, @QueryParam("zone") int zone) {
        return response("express", quotes.quote(new Shipment(grams, zone), true));
    }

    @GET
    @Path("/quote/legacy")
    public QuoteResponse legacy(@QueryParam("grams") int grams, @QueryParam("zone") int zone) {
        return response("legacy", legacy.quote(new Shipment(grams, zone)));
    }

    private QuoteResponse response(String service, java.math.BigDecimal amount) {
        return new QuoteResponse(service, amount, "EUR");
    }
}
