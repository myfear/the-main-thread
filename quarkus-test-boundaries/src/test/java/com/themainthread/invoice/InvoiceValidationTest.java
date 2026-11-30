package com.themainthread.invoice;

import static io.restassured.RestAssured.given;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

@QuarkusTest
class InvoiceValidationTest {

    @InjectMock
    FraudScorePort fraudScorePort;

    @ParameterizedTest
    @ValueSource(strings = {
            "null",
            "{\"vendor\":\"\",\"amount\":4200.00}",
            "{\"vendor\":\"   \",\"amount\":4200.00}",
            "{\"vendor\":null,\"amount\":4200.00}",
            "{\"vendor\":\"Acme GmbH\",\"amount\":null}",
            "{\"vendor\":\"Acme GmbH\",\"amount\":0}",
            "{\"vendor\":\"Acme GmbH\",\"amount\":-1}",
            "{\"vendor\":\"Acme GmbH\",\"amount\":3999.999}",
            "{\"vendor\":\"Acme GmbH\",\"amount\":100000000000000000.00}"
    })
    void rejectsEachInvalidFieldBeforeCallingFraud(String body) {
        assertRejectedBeforeFraud(body);
    }

    @Test
    void rejectsVendorLongerThanTheColumnBeforeCallingFraud() {
        assertRejectedBeforeFraud("{\"vendor\":\"" + "v".repeat(256) + "\",\"amount\":4200.00}");
    }

    private void assertRejectedBeforeFraud(String body) {
        given()
                .contentType(ContentType.JSON)
                .body(body)
                .when().post("/invoices")
                .then().statusCode(400);

        verifyNoInteractions(fraudScorePort);
    }
}
