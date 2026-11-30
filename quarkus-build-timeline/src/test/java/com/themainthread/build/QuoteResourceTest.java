package com.themainthread.build;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class QuoteResourceTest {
    @TestHTTPResource("/quotes")
    URI endpoint;

    @Inject
    ObjectMapper mapper;

    @Test
    void standardShippingIsAddedBelowThreshold() throws Exception {
        assertQuote("subtotal=42.00", "42.00", "4.90", "46.90");
    }

    @Test
    void standardShippingIsFreeAtThreshold() throws Exception {
        assertQuote("subtotal=100.00", "100.00", "0.00", "100.00");
    }

    @Test
    void expressShippingStillCostsAboveThreshold() throws Exception {
        assertQuote("subtotal=150.00&express=true", "150.00", "9.90", "159.90");
    }

    @Test
    void rejectsNegativeMissingAndFractionalCentAmounts() throws Exception {
        for (String query : new String[] { "subtotal=-1", "", "subtotal=1.001" }) {
            assertEquals(400, request(query).statusCode(), query);
        }
    }

    private void assertQuote(String query, String subtotal, String shipping, String total) throws Exception {
        HttpResponse<String> response = request(query);
        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("content-type").orElse("").startsWith("application/json"));
        JsonNode json = mapper.readTree(response.body());
        assertEquals(new java.math.BigDecimal(subtotal), json.get("subtotal").decimalValue().setScale(2));
        assertEquals(new java.math.BigDecimal(shipping), json.get("shipping").decimalValue().setScale(2));
        assertEquals(new java.math.BigDecimal(total), json.get("total").decimalValue().setScale(2));
    }

    private HttpResponse<String> request(String query) throws Exception {
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            return client.send(HttpRequest.newBuilder(URI.create(endpoint + "?" + query))
                    .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
