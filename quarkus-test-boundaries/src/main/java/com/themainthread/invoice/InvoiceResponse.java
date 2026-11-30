package com.themainthread.invoice;

import java.math.BigDecimal;

public record InvoiceResponse(long id, String vendor, BigDecimal amount, Risk risk) {
}
