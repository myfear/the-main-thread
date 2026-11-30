package com.themainthread.invoice;

import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.rest.client.inject.RestClient;

@ApplicationScoped
public class HttpFraudScoreAdapter implements FraudScorePort {

    private final FraudScoreClient client;

    public HttpFraudScoreAdapter(@RestClient FraudScoreClient client) {
        this.client = client;
    }

    @Override
    public double score(String vendor) {
        return client.fetch(vendor).score();
    }
}
