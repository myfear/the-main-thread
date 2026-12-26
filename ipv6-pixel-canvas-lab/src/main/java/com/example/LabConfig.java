package com.example;

import io.smallrye.config.ConfigMapping;

@ConfigMapping(prefix = "lab")
interface LabConfig {
    enum Mode {
        OFF, PIPE, DIRECT
    }

    Mode capture();
}
