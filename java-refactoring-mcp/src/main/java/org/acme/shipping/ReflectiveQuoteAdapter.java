package org.acme.shipping;

import jakarta.enterprise.context.ApplicationScoped;

import java.lang.reflect.InvocationTargetException;
import java.math.BigDecimal;

@ApplicationScoped
public class ReflectiveQuoteAdapter {

    private final ShippingQuoteService delegate;

    public ReflectiveQuoteAdapter(ShippingQuoteService delegate) {
        this.delegate = delegate;
    }

    public BigDecimal quote(Shipment shipment) {
        try {
            var method = ShippingQuoteService.class.getMethod("quote", Shipment.class);
            return (BigDecimal) method.invoke(delegate, shipment);
        } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException("reflective quote lookup failed", e);
        }
    }
}
