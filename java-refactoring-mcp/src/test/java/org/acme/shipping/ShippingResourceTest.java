package org.acme.shipping;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

@QuarkusTest
class ShippingResourceTest {

    @Test
    void standardQuoteForSevenHundredFiftyGramsInZoneTwo() {
        given().queryParam("grams", 750).queryParam("zone", 2)
                .when().get("/shipping/quote")
                .then().statusCode(200)
                .body("service", equalTo("standard"))
                .body("amount", equalTo(11.00f))
                .body("currency", equalTo("EUR"));
    }

    @Test
    void expressQuoteAddsTheExpressFee() {
        given().queryParam("grams", 750).queryParam("zone", 2)
                .when().get("/shipping/quote/express")
                .then().statusCode(200)
                .body("service", equalTo("express"))
                .body("amount", equalTo(18.00f));
    }

    @Test
    void legacyAdapterReturnsTheSameStandardQuote() {
        given().queryParam("grams", 750).queryParam("zone", 2)
                .when().get("/shipping/quote/legacy")
                .then().statusCode(200)
                .body("service", equalTo("legacy"))
                .body("amount", equalTo(11.00f));
    }

    @ParameterizedTest
    @CsvSource({"0,2", "30001,2", "750,0", "750,6"})
    void rejectsWeightsAndZonesOutsideTheSupportedRange(int grams, int zone) {
        given().queryParam("grams", grams).queryParam("zone", zone)
                .when().get("/shipping/quote")
                .then().statusCode(400)
                .body("error", org.hamcrest.Matchers.notNullValue());
    }
}
