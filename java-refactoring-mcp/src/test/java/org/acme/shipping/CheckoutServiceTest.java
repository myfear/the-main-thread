package org.acme.shipping;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

@QuarkusTest
class CheckoutServiceTest {

    @Inject
    CheckoutService checkout;

    @Test
    void totalUsesTheStandardQuote() {
        assertEquals(new BigDecimal("11.00"), checkout.total(new Shipment(750, 2)));
    }

    @Test
    void auditLineStillFormatsTheShipment() {
        assertEquals("shipment 750g to zone 2", checkout.auditLine(new Shipment(750, 2)));
    }
}
