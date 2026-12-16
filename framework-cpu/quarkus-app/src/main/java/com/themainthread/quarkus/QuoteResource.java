package com.themainthread.quarkus;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.jboss.resteasy.reactive.RestResponse;

import com.themainthread.quote.Pricing;
import com.themainthread.quote.Quote;
import com.themainthread.quote.QuoteRequest;

@Path("/quotes")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class QuoteResource {
    private final Pricing pricing;

    public QuoteResource(Pricing pricing) {
        this.pricing = pricing;
    }

    @POST
    public RestResponse<Quote> quote(QuoteRequest request) {
        try {
            return pricing.quote(request).map(RestResponse::ok).orElseGet(RestResponse::notFound);
        } catch (IllegalArgumentException invalid) {
            return RestResponse.status(RestResponse.Status.BAD_REQUEST);
        }
    }
}
