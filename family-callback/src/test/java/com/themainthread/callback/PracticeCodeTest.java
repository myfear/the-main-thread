package com.themainthread.callback;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PracticeCodeTest {
    @ParameterizedTest
    @CsvSource({
            "59, 287082",
            "1111111109, 081804",
            "1111111111, 050471",
            "1234567890, 005924",
            "2000000000, 279037",
            "20000000000, 353130"
    })
    void lastSixDigitsOfRfc6238Sha1Examples(long epochSecond, String expected) {
        assertEquals(expected, PracticeCode.at(Instant.ofEpochSecond(epochSecond)));
    }

    @Test
    void switchesCountersOnTheBoundary() {
        assertEquals("755224", PracticeCode.at(Instant.ofEpochSecond(29, 999_999_999)));
        assertEquals("287082", PracticeCode.at(Instant.ofEpochSecond(30)));
        assertEquals("359152", PracticeCode.at(Instant.ofEpochSecond(60)));
    }
}
