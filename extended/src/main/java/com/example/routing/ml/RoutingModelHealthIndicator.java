package com.example.routing.ml;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Reports the active routing model at {@code /actuator/health}. Without a model the service still
 * routes with the fee-based fallback, so the status stays UP and the details say so.
 */
@Component
public class RoutingModelHealthIndicator implements HealthIndicator {

    private final RoutingModelService modelService;

    public RoutingModelHealthIndicator(RoutingModelService modelService) {
        this.modelService = modelService;
    }

    @Override
    public Health health() {
        Health.Builder health = Health.up();
        modelService.currentModel().ifPresentOrElse(
                model -> health
                        .withDetail("version", model.version())
                        .withDetail("origin", model.origin())
                        .withDetail("createdAt", model.createdAt())
                        .withDetail("accuracy", model.metrics().accuracy())
                        .withDetail("modelGainCaptured", model.metrics().businessValue().modelGainCaptured()),
                () -> health.withDetail("model", "none, decisions use the fee-based fallback"));
        modelService.lastRetraining().ifPresent(result -> health
                .withDetail("lastRetraining", result.reason())
                .withDetail("lastRetrainingAt", result.finishedAt()));
        return health.build();
    }
}
