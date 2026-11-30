package com.themainthread.pixoo.orders;

import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.health.HealthCheck;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.Readiness;

@Readiness
@ApplicationScoped
public class OrderReadiness implements HealthCheck {
    private final OrdersConfig config;

    public OrderReadiness(OrdersConfig config) {
        this.config = config;
    }

    @Override
    public HealthCheckResponse call() {
        return HealthCheckResponse.named("accepting orders").status(config.acceptingTraffic()).build();
    }
}
