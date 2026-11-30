package com.themainthread.build;

import java.math.BigDecimal;

public record ShippingQuote(BigDecimal subtotal, BigDecimal shipping, BigDecimal total) {
}
