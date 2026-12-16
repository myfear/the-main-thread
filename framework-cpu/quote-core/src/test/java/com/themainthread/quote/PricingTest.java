package com.themainthread.quote;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class PricingTest {
    private static final Pricing SCAN = new Pricing("scan");
    private static final Pricing INDEXED = new Pricing("indexed");

    @Test
    void priceTiesGoToTheAlphabeticallyFirstCarrier() {
        // ZipPost has the same price and appears first in the table.
        assertEquals(new Quote("SwiftShip", "STANDARD", 549, 2),
                SCAN.quote(new QuoteRequest("80331", 1_800, 2)).orElseThrow());
    }

    @Test
    void selectsTheCheapestServiceWithinTheDeadline() {
        assertEquals(new Quote("BoxLine", "EXPRESS", 849, 1),
                SCAN.quote(new QuoteRequest("01067", 1_800, 1)).orElseThrow());
        assertEquals(new Quote("BoxLine", "ECONOMY", 499, 3),
                SCAN.quote(new QuoteRequest("01067", 1_800, 4)).orElseThrow());
        assertEquals(new Quote("BoxLine", "SAVER", 474, 5),
                SCAN.quote(new QuoteRequest("01067", 1_800, 5)).orElseThrow());
    }

    @Test
    void weightLimitsAreInclusiveAndEachStartedKilogramCosts25Cents() {
        assertEquals(449, standardPrice(500));
        assertEquals(524, standardPrice(501));
        assertEquals(524, standardPrice(1_000));
        assertEquals(549, standardPrice(1_001));
        assertEquals(549, standardPrice(2_000));
        assertEquals(724, standardPrice(2_001));
    }

    private int standardPrice(int grams) {
        return SCAN.quote(new QuoteRequest("80331", grams, 2)).orElseThrow().priceCents();
    }

    @Test
    void bothStrategiesAgreeAcrossAllPrefixesDeadlinesAndWeightBands() {
        for (int prefix = 0; prefix < 100; prefix++) {
            String postalCode = (prefix < 10 ? "0" : "") + prefix + "000";
            for (int days = 1; days <= 5; days++) {
                for (int grams : List.of(1, 500, 501, 2_000, 2_001, 5_000, 5_001, 10_000, 10_001, 20_000)) {
                    QuoteRequest request = new QuoteRequest(postalCode, grams, days);
                    Quote expected = SCAN.quote(request).orElseThrow();
                    assertTrue(expected.deliveryDays() <= days, request::toString);
                    assertEquals(expected, INDEXED.quote(request).orElseThrow(), request::toString);
                }
            }
        }
    }

    @Test
    void acceptsOversizedParcelsButReturnsNoQuote() {
        for (Pricing pricing : List.of(SCAN, INDEXED)) {
            assertTrue(pricing.quote(new QuoteRequest("99999", 20_001, 5)).isEmpty());
            assertTrue(pricing.quote(new QuoteRequest("00000", Integer.MAX_VALUE, 5)).isEmpty());
        }
    }

    @Test
    void rejectsInvalidRequests() {
        assertThrows(IllegalArgumentException.class, () -> SCAN.quote(null));
        for (QuoteRequest request : List.of(
                new QuoteRequest(null, 1, 1),
                new QuoteRequest("8093", 1, 1),
                new QuoteRequest("123456", 1, 1),
                new QuoteRequest("80A31", 1, 1),
                new QuoteRequest("８０３３１", 1, 1),
                new QuoteRequest("80331", 0, 1),
                new QuoteRequest("80331", -1, 1),
                new QuoteRequest("80331", 1, 0),
                new QuoteRequest("80331", 1, 6))) {
            assertThrows(IllegalArgumentException.class, () -> SCAN.quote(request), request::toString);
        }
    }

    @Test
    void rejectsUnknownStrategies() {
        assertThrows(IllegalArgumentException.class, () -> new Pricing("index"));
    }
}
