package com.themainthread.invoice;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class InvoiceRiskCalculatorTest {

    private final InvoiceRiskCalculator calculator = new InvoiceRiskCalculator();

    @ParameterizedTest
    @CsvSource({
            "3999.99, 0.10, LOW",
            "4000.00, 0.10, MEDIUM",
            "4000.01, 0.10, MEDIUM",
            "9999.99, 0.10, MEDIUM",
            "10000.00, 0.10, HIGH",
            "10000.01, 0.10, HIGH",
            "100.00, 0.849, LOW",
            "100.00, 0.85, HIGH"
    })
    void classifiesAmountAndFraudBoundaries(String amount, double fraudScore, Risk expected) {
        var draft = new InvoiceDraft("Acme GmbH", new BigDecimal(amount));

        assertEquals(expected, calculator.assess(draft, fraudScore));
    }
}
