package org.acme.shipping;

import java.math.BigDecimal;

public record QuoteResponse(String service, BigDecimal amount, String currency) {
}
