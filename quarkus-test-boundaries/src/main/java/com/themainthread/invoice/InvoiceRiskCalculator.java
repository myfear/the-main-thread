package com.themainthread.invoice;

import java.math.BigDecimal;

public final class InvoiceRiskCalculator {

    public Risk assess(InvoiceDraft invoice, double fraudScore) {
        if (fraudScore >= 0.85d || invoice.amount().compareTo(new BigDecimal("10000.00")) >= 0) {
            return Risk.HIGH;
        }
        if (invoice.amount().compareTo(new BigDecimal("4000.00")) >= 0) {
            return Risk.MEDIUM;
        }
        return Risk.LOW;
    }
}
