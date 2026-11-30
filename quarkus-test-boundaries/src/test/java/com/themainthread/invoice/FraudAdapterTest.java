package com.themainthread.invoice;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
@WithTestResource(FraudApiResource.class)
class FraudAdapterTest {

    @Inject
    HttpFraudScoreAdapter adapter;

    @Test
    void sendsTheVendorAndReadsTheRemoteScore() {
        assertEquals(0.93d, adapter.score("Acme & Sons"), 0.000001d);
    }
}
