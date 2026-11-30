package org.acme.shipping;

import jakarta.enterprise.context.ApplicationScoped;

import java.math.BigDecimal;

@ApplicationScoped
public class CheckoutService {

    private final ShippingQuoteService quotes;
    private final AuditFormatter audit;

    public CheckoutService(ShippingQuoteService quotes, AuditFormatter audit) {
        this.quotes = quotes;
        this.audit = audit;
    }

    public BigDecimal total(Shipment shipment) {
        return quotes.quote(shipment);
    }

    public String auditLine(Shipment shipment) {
        return audit.quote(shipment);
    }
}
