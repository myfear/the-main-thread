package com.themainthread.invoice;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class OriginalInvoiceRiskCalculatorTest {

    private final InvoiceRiskCalculator calculator = new InvoiceRiskCalculator();

    @Test
    void flagsLargeInvoicesAsHighRisk() {
        assertEquals(Risk.HIGH, calculator.assess(new InvoiceDraft("unknown", new BigDecimal("12000.00")), 0.01d));
    }

    @Test
    void returnsMediumRiskInsideTheBand() {
        assertEquals(Risk.MEDIUM, calculator.assess(new InvoiceDraft("Acme GmbH", new BigDecimal("4200.00")), 0.10d));
    }
}
