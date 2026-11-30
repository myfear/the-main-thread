package com.example;

import java.util.Optional;

import io.smallrye.config.ConfigMapping;

@ConfigMapping(prefix = "export")
public interface ExportConfig {
    Optional<String> recipientPublicKey();
}
