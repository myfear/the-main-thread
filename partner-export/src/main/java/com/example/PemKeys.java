package com.example;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.openssl.PEMParser;

final class PemKeys {
    private static final int MAX_PEM_BYTES = 16 * 1024;

    private PemKeys() {
    }

    static SubjectPublicKeyInfo publicKeyInfo(Path path) throws IOException {
        if (read(path) instanceof SubjectPublicKeyInfo info) {
            return info;
        }
        throw new IOException("Expected a SubjectPublicKeyInfo PEM (PUBLIC KEY).");
    }

    static PrivateKeyInfo privateKeyInfo(Path path) throws IOException {
        if (read(path) instanceof PrivateKeyInfo info) {
            return info;
        }
        throw new IOException("Expected an unencrypted PKCS#8 PEM (PRIVATE KEY).");
    }

    private static Object read(Path path) throws IOException {
        byte[] bytes;
        try (var input = Files.newInputStream(path)) {
            bytes = input.readNBytes(MAX_PEM_BYTES + 1);
        }
        if (bytes.length > MAX_PEM_BYTES) {
            throw new IOException("PEM file exceeds 16 KiB.");
        }
        try (var parser = new PEMParser(new StringReader(new String(bytes, StandardCharsets.US_ASCII)))) {
            Object key = parser.readObject();
            if (parser.readObject() != null) {
                throw new IOException("Expected one PEM key per file.");
            }
            return key;
        }
    }
}
