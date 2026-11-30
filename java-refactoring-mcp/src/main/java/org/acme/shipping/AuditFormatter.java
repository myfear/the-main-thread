package org.acme.shipping;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class AuditFormatter {

    public String quote(Shipment shipment) {
        return "shipment " + shipment.grams() + "g to zone " + shipment.zone();
    }
}
