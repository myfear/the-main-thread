package com.themainthread.build;

import java.math.BigDecimal;
import java.math.RoundingMode;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.BadRequestException;

@ApplicationScoped
public class QuoteService {
    private static final BigDecimal FREE_SHIPPING_THRESHOLD = new BigDecimal("100.00");
    private static final BigDecimal STANDARD_SHIPPING = new BigDecimal("4.90");
    private static final BigDecimal EXPRESS_SHIPPING = new BigDecimal("9.90");

    public ShippingQuote quote(BigDecimal subtotal, boolean express) {
        if (subtotal == null || subtotal.signum() < 0) {
            throw new BadRequestException("subtotal must be a non-negative amount");
        }
        final BigDecimal amount;
        try {
            amount = subtotal.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new BadRequestException("subtotal must have at most two decimal places");
        }
        BigDecimal shipping = express ? EXPRESS_SHIPPING
                : amount.compareTo(FREE_SHIPPING_THRESHOLD) >= 0 ? new BigDecimal("0.00") : STANDARD_SHIPPING;
        return new ShippingQuote(amount, shipping, amount.add(shipping));
    }
}
