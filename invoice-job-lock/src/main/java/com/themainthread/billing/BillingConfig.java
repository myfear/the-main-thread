package com.themainthread.billing;

import io.smallrye.config.ConfigMapping;

@ConfigMapping(prefix = "billing")
public interface BillingConfig {
    String replica();
}
