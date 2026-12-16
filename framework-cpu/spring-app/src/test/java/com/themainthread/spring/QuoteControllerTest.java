package com.themainthread.spring;

import com.themainthread.quote.Quote;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class QuoteControllerTest {
    private RestTestClient client;

    @BeforeEach
    void connect(@LocalServerPort int port) {
        client = RestTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void returnsTheCheapestEligibleQuote() {
        post("""
                {"postalCode":"80331","weightGrams":1800,"maxDeliveryDays":2}
                """).expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .expectBody(Quote.class).isEqualTo(new Quote("SwiftShip", "STANDARD", 549, 2));
    }

    @Test
    void distinguishesNoEligibleRateFromAnInvalidRequest() {
        post("""
                {"postalCode":"80331","weightGrams":20001,"maxDeliveryDays":1}
                """).expectStatus().isNotFound().expectBody().isEmpty();
        post("""
                {"postalCode":"80331","weightGrams":0,"maxDeliveryDays":1}
                """).expectStatus().isBadRequest().expectBody().isEmpty();
    }

    @Test
    void rejectsMalformedOrUnreadableJson() {
        post("{").expectStatus().isBadRequest().expectBody().isEmpty();
        post("""
                {"postalCode":"80331","weightGrams":"heavy","maxDeliveryDays":2}
                """).expectStatus().isBadRequest().expectBody().isEmpty();
    }

    private RestTestClient.ResponseSpec post(String json) {
        return client.post().uri("/quotes").contentType(MediaType.APPLICATION_JSON).body(json).exchange();
    }
}
