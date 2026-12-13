package com.themainthread.memory;

import java.net.URI;
import java.time.Duration;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

@ConfigMapping(prefix = "memory")
public interface MemoryConfig {

    @WithDefault("http://127.0.0.1:9287")
    URI opensearchUrl();

    @WithDefault("coding-agent-memory-v1")
    String index();

    @WithDefault("demo-team")
    String team();

    @WithDefault("checkout")
    String project();

    @WithDefault("P7D")
    Duration retention();
}
