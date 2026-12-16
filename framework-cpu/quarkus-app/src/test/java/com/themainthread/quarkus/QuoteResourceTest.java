package com.themainthread.quarkus;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.equalTo;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

@QuarkusTest
class QuoteResourceTest {
    @Test
    void quotesTheCheapestEligibleService() {
        quote("""
                {"postalCode":"80331","weightGrams":1800,"maxDeliveryDays":2}
                """).statusCode(200).contentType(ContentType.JSON)
                .body("carrier", equalTo("SwiftShip"))
                .body("service", equalTo("STANDARD"))
                .body("priceCents", equalTo(549))
                .body("deliveryDays", equalTo(2));
    }

    @Test
    void rejectsInvalidInput() {
        quote("""
                {"postalCode":"invalid","weightGrams":1800,"maxDeliveryDays":2}
                """).statusCode(400).body(emptyString());
    }

    @Test
    void rejectsMalformedJson() {
        quote("{").statusCode(400).body(emptyString());
    }

    @Test
    void rejectsInvalidFieldType() {
        // Quarkus includes Jackson diagnostics in the response in dev and test mode.
        wrongFieldType().statusCode(400);
    }

    ValidatableResponse wrongFieldType() {
        return quote("""
                {"postalCode":"80331","weightGrams":"heavy","maxDeliveryDays":2}
                """);
    }

    @Test
    void returnsNotFoundForAnOverweightParcel() {
        quote("""
                {"postalCode":"80331","weightGrams":20001,"maxDeliveryDays":2}
                """).statusCode(404).body(emptyString());
    }

    private ValidatableResponse quote(String body) {
        return given().contentType(ContentType.JSON).body(body).post("/quotes").then();
    }
}
