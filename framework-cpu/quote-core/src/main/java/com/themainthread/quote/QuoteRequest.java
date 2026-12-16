package com.themainthread.quote;

public record QuoteRequest(String postalCode, int weightGrams, int maxDeliveryDays) {
}
