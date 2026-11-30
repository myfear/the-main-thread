package com.themainthread.pixoo.orders;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

@ConfigMapping(prefix = "orders")
public interface OrdersConfig {
    @WithDefault("true")
    boolean acceptingTraffic();
}
