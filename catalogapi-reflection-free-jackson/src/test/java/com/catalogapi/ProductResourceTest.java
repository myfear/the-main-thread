package com.catalogapi;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.jboss.logging.Logger;
import org.junit.jupiter.api.Test;

import com.catalogapi.json.Money;
import com.catalogapi.json.MoneySerializer;
import com.catalogapi.json.Page;
import com.catalogapi.json.ProductSummary;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import tools.jackson.databind.json.JsonMapper;

@QuarkusTest
class ProductResourceTest extends JsonContractAssertions {

    private static final Logger LOG = Logger.getLogger(ProductResourceTest.class);

    @Inject
    JsonMapper mapper;

    @Test
    void selectsRequestedSerializers() {
        boolean generated = switch (System.getProperty("catalog.mode", "baseline")) {
            case "baseline" -> false;
            case "reflection-free" -> true;
            default -> throw new IllegalArgumentException("Use baseline or reflection-free");
        };

        for (Class<?> type : new Class<?>[] { Product.class, ProductSummary.class, Page.class }) {
            String serializer = serializerFor(type);
            assertEquals(generated, serializer.endsWith("$quarkusjacksonserializer"), serializer);
        }
        assertEquals(MoneySerializer.class.getName(), serializerFor(Money.class));
    }

    private String serializerFor(Class<?> type) {
        String name = mapper._serializationContext().findValueSerializer(type).getClass().getName();
        LOG.infof("%s -> %s", type.getSimpleName(), name);
        return name;
    }
}
