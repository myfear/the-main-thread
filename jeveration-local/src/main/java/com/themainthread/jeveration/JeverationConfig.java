package com.themainthread.jeveration;

import java.net.URI;

import io.smallrye.config.ConfigMapping;

@ConfigMapping(prefix = "jeveration")
public interface JeverationConfig {
    URI workerUrl();
}
