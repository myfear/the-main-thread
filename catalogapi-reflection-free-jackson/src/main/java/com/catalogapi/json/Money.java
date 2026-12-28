package com.catalogapi.json;

import tools.jackson.databind.annotation.JsonSerialize;

@JsonSerialize(using = MoneySerializer.class)
public record Money(String currency, long amountMinor) {
}
