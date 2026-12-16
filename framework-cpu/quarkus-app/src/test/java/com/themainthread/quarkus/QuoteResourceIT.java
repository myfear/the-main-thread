package com.themainthread.quarkus;

import static org.hamcrest.Matchers.emptyString;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusIntegrationTest;

@QuarkusIntegrationTest
class QuoteResourceIT extends QuoteResourceTest {
    @Override
    @Test
    void rejectsInvalidFieldType() {
        wrongFieldType().statusCode(400).body(emptyString());
    }
}
