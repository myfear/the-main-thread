package com.themainthread.callback;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class PracticeCode {
    static final int PERIOD_SECONDS = 30;

    // Public SHA-1 test key from RFC 6238, Appendix B. Everyone gets the same exercise.
    private static final SecretKeySpec EXAMPLE_KEY = new SecretKeySpec(
            "12345678901234567890".getBytes(StandardCharsets.US_ASCII), "HmacSHA1");

    private PracticeCode() {
    }

    static String at(Instant now) {
        long counter = now.getEpochSecond() / PERIOD_SECONDS;
        byte[] input = ByteBuffer.allocate(Long.BYTES).putLong(counter).array();
        try {
            Mac mac = Mac.getInstance(EXAMPLE_KEY.getAlgorithm());
            mac.init(EXAMPLE_KEY);
            byte[] hash = mac.doFinal(input);
            int offset = hash[hash.length - 1] & 0x0f;
            int value = ByteBuffer.wrap(hash).getInt(offset) & 0x7fff_ffff;
            return String.format(Locale.ROOT, "%06d", value % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot compute the practice code", e);
        }
    }
}
