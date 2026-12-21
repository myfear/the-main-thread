package com.themainthread;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import io.quarkus.runtime.Startup;

@Startup
@ApplicationScoped
public class FieldCipher {
    private static final String VERSION = "v1:";
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec key;

    public FieldCipher(@ConfigProperty(name = "vendor.field-key") String encodedKey) {
        byte[] bytes = Base64.getDecoder().decode(encodedKey);
        if (bytes.length != 32) {
            throw new IllegalArgumentException("FIELD_KEY must contain 32 Base64-encoded bytes");
        }
        key = new SecretKeySpec(bytes, "AES");
    }

    String encrypt(UUID id, String field, String value) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            Cipher cipher = initialize(Cipher.ENCRYPT_MODE, nonce, id, field);
            byte[] encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            byte[] envelope = ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array();
            return VERSION + Base64.getEncoder().encodeToString(envelope);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot encrypt vendor field", e);
        }
    }

    String decrypt(UUID id, String field, String value) {
        try {
            if (!value.startsWith(VERSION)) {
                throw new IllegalArgumentException();
            }
            ByteBuffer envelope = ByteBuffer.wrap(Base64.getDecoder().decode(value.substring(VERSION.length())));
            if (envelope.remaining() < NONCE_BYTES + TAG_BITS / 8) {
                throw new IllegalArgumentException();
            }
            byte[] nonce = new byte[NONCE_BYTES];
            envelope.get(nonce);
            Cipher cipher = initialize(Cipher.DECRYPT_MODE, nonce, id, field);
            byte[] plaintext = cipher.doFinal(envelope.array(), NONCE_BYTES, envelope.remaining());
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Cannot authenticate vendor field", e);
        }
    }

    private Cipher initialize(int mode, byte[] nonce, UUID id, String field) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD((VERSION + "vendor:" + id + ":" + field).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
}
