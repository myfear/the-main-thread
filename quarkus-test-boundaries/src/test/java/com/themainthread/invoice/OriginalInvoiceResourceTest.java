package com.themainthread.invoice;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

@QuarkusTest
class OriginalInvoiceResourceTest {

    @InjectMock
    FraudScorePort fraudScorePort;

    @Test
    void createsInvoiceAndReturnsRisk() {
        when(fraudScorePort.score(anyString())).thenReturn(0.10d);

        given()
                .contentType(ContentType.JSON)
                .body("""
                        {"vendor":"Acme GmbH","amount":4200.00}
                        """)
                .when().post("/invoices")
                .then()
                .statusCode(201)
                .body("risk", equalTo("MEDIUM"));
    }

    @Test
    void rejectsInvalidPayload() {
        given()
                .contentType(ContentType.JSON)
                .body("""
                        {"vendor":"","amount":-1}
                        """)
                .when().post("/invoices")
                .then().statusCode(400);
    }
}
