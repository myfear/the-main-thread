package com.themainthread.quarkus;

import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import com.themainthread.quote.Pricing;

import io.quarkus.runtime.Startup;

class PricingBeans {
    @Produces
    @Singleton
    @Startup
    Pricing pricing(PricingConfig config) {
        return new Pricing(config.strategy());
    }
}
