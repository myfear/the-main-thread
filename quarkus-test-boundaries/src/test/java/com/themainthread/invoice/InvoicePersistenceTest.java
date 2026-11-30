package com.themainthread.invoice;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

@QuarkusTest
class InvoicePersistenceTest {

    @InjectMock
    FraudScorePort fraudScorePort;

    @Inject
    AgroalDataSource dataSource;

    @Test
    void storesTheInvoiceReturnedByTheApi() throws Exception {
        when(fraudScorePort.score("Acme GmbH")).thenReturn(0.10d);

        var response = given()
                .contentType(ContentType.JSON)
                .body("""
                        {"vendor":"  Acme GmbH  ","amount":4200.00}
                        """)
                .when().post("/invoices")
                .then().statusCode(201)
                .extract().as(InvoiceResponse.class);

        assertEquals(Risk.MEDIUM, response.risk());
        verify(fraudScorePort).score("Acme GmbH");

        try (var connection = dataSource.getConnection();
                var query = connection.prepareStatement("select vendor, amount, risk from invoices where id = ?")) {
            query.setLong(1, response.id());
            try (var row = query.executeQuery()) {
                assertTrue(row.next(), "The returned invoice must be committed");
                assertEquals("Acme GmbH", row.getString("vendor"));
                assertEquals(0, new BigDecimal("4200.00").compareTo(row.getBigDecimal("amount")));
                assertEquals("MEDIUM", row.getString("risk"));
            }
        }
    }
}
