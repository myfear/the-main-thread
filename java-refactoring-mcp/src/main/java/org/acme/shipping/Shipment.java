package org.acme.shipping;

import java.math.BigDecimal;

public record Shipment(int grams, int zone) {

    public static final int MAX_GRAMS = 30_000;
    public static final int MIN_ZONE = 1;
    public static final int MAX_ZONE = 5;

    public Shipment {
        if (grams < 1 || grams > MAX_GRAMS) {
            throw new IllegalArgumentException("grams must be between 1 and " + MAX_GRAMS);
        }
        if (zone < MIN_ZONE || zone > MAX_ZONE) {
            throw new IllegalArgumentException("zone must be between " + MIN_ZONE + " and " + MAX_ZONE);
        }
    }

    public BigDecimal weightUnits() {
        return BigDecimal.valueOf((grams + 499) / 500);
    }
}
