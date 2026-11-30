package org.acme.shipping;

import java.math.BigDecimal;

public interface ShippingQuoteService {

    BigDecimal quote(Shipment shipment);

    BigDecimal quote(Shipment shipment, boolean express);
}
