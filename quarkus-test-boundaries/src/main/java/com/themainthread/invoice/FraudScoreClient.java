package com.themainthread.invoice;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

@RegisterRestClient(configKey = "fraud-api")
@Path("/risk")
public interface FraudScoreClient {

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    FraudScorePayload fetch(@QueryParam("vendor") String vendor);

    record FraudScorePayload(double score) {
    }
}
