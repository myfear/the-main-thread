package org.acme.shipping;

import jakarta.enterprise.context.ApplicationScoped;

import java.math.BigDecimal;

@ApplicationScoped
public class DefaultShippingQuoteService implements ShippingQuoteService {

    private static final BigDecimal BASE_FEE = new BigDecimal("5.00");
    private static final BigDecimal ZONE_FEE = new BigDecimal("1.00");
    private static final BigDecimal WEIGHT_FEE = new BigDecimal("2.00");
    private static final BigDecimal EXPRESS_FEE = new BigDecimal("7.00");

    @Override
    public BigDecimal quote(Shipment shipment) {
        return BASE_FEE
                .add(ZONE_FEE.multiply(BigDecimal.valueOf(shipment.zone())))
                .add(WEIGHT_FEE.multiply(shipment.weightUnits()));
    }

    @Override
    public BigDecimal quote(Shipment shipment, boolean express) {
        BigDecimal amount = quote(shipment);
        return express ? amount.add(EXPRESS_FEE) : amount;
    }
}
