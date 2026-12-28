package com.catalogapi.json;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

public class MoneySerializer extends StdSerializer<Money> {

    public MoneySerializer() {
        super(Money.class);
    }

    @Override
    public void serialize(Money value, JsonGenerator generator, SerializationContext context) throws JacksonException {
        generator.writeStartObject();
        generator.writeStringProperty("currency", value.currency());
        generator.writeNumberProperty("amountMinor", value.amountMinor());
        generator.writeStringProperty("display", value.currency() + " " + formatMinor(value.amountMinor()));
        generator.writeEndObject();
    }

    private static String formatMinor(long amountMinor) {
        long major = amountMinor / 100;
        long minor = Math.abs(amountMinor % 100);
        return major + "." + (minor < 10 ? "0" : "") + minor;
    }
}
