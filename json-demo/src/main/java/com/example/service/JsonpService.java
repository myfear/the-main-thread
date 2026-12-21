package com.example.service;

import static io.quarkus.jsonp.JsonProviderHolder.jsonProvider;

import java.io.StringReader;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;

@ApplicationScoped
public class JsonpService {
    public String buildProductJson(Long id, String name, Double price, Integer stock) {
        JsonObject product = jsonProvider().createObjectBuilder()
                .add("id", id)
                .add("name", name)
                .add("price", BigDecimal.valueOf(price))
                .add("stock_quantity", stock)
                .add("metadata", jsonProvider().createObjectBuilder()
                        .add("featured", true)
                        .add("tags", jsonProvider().createArrayBuilder()
                                .add("electronics").add("computers")))
                .build();
        return product.toString();
    }

    public Map<String, Object> parseProductJson(String jsonString) {
        JsonObject obj = readProduct(jsonString);
        Map<String, Object> result = new HashMap<>();
        result.put("id", obj.getJsonNumber("id").longValue());
        result.put("name", obj.getString("name"));
        result.put("price", obj.getJsonNumber("price").doubleValue());
        return result;
    }

    private JsonObject readProduct(String json) {
        try (JsonReader reader = jsonProvider().createReader(new StringReader(json))) {
            return reader.readObject();
        }
    }

    public String applyDiscount(String json, double percent) {
        JsonObject product = readProduct(json);
        double newPrice = product.getJsonNumber("price").doubleValue() * (1 - percent / 100);
        JsonObject updated = jsonProvider().createObjectBuilder(product)
                .add("price", newPrice)
                .add("discount_applied", percent)
                .build();
        return updated.toString();
    }
}
