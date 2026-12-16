package com.themainthread.quarkus;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

@ConfigMapping(prefix = "pricing")
public interface PricingConfig {
    @WithDefault("scan")
    String strategy();
}
