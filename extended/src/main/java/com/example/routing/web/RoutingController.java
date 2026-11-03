package com.example.routing.web;

import com.example.routing.domain.CardBrand;
import com.example.routing.domain.CardType;
import com.example.routing.domain.Route;
import com.example.routing.domain.Transaction;
import com.example.routing.ml.FeatureEncoder;
import com.example.routing.ml.ModelMetrics;
import com.example.routing.ml.RoutingModelService;
import com.example.routing.ml.TrainedModel;
import com.example.routing.service.RouteHealthRegistry;
import com.example.routing.service.RoutingDecision;
import com.example.routing.service.RoutingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/routing")
public class RoutingController {

    private final RoutingService routingService;
    private final RoutingModelService modelService;
    private final RouteHealthRegistry healthRegistry;

    public RoutingController(RoutingService routingService, RoutingModelService modelService,
                             RouteHealthRegistry healthRegistry) {
        this.routingService = routingService;
        this.modelService = modelService;
        this.healthRegistry = healthRegistry;
    }

    @PostMapping("/decisions")
    public RoutingDecision decide(@Valid @RequestBody Transaction transaction) {
        return routingService.route(transaction);
    }

    @GetMapping("/routes")
    public List<RouteInfo> routes() {
        return Arrays.stream(Route.values()).map(this::toInfo).toList();
    }

    @PutMapping("/routes/{route}/availability")
    public RouteInfo setAvailability(@PathVariable Route route, @Valid @RequestBody AvailabilityRequest request) {
        healthRegistry.setAvailable(route, request.available());
        return toInfo(route);
    }

    @GetMapping("/model")
    public ModelInfo model() {
        return modelService.currentModel()
                .map(ModelInfo::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No routing model loaded"));
    }

    /** Trains a candidate model; 409 Conflict if it fails the quality gate and the active model is kept. */
    @PostMapping("/model/retrain")
    public ModelInfo retrain() {
        RoutingModelService.RetrainResult result = modelService.retrain();
        if (!result.activated()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, result.reason());
        }
        return ModelInfo.from(result.active());
    }

    private RouteInfo toInfo(Route route) {
        return new RouteInfo(route, route.description(), healthRegistry.isAvailable(route), route.brands(),
                route.cardTypes(), route.currencies(), route.domesticOnly(), route.maxAmount(),
                route.feeBasisPoints(), route.fixedFee());
    }

    public record AvailabilityRequest(@NotNull Boolean available) {
    }

    public record RouteInfo(Route route, String description, boolean available, Set<CardBrand> cardBrands,
                            Set<CardType> cardTypes, Set<String> currencies, boolean domesticOnly,
                            BigDecimal maxAmount, int feeBasisPoints, BigDecimal fixedFee) {
    }

    public record ModelInfo(String version, TrainedModel.Origin origin, Instant createdAt,
                            List<String> features, List<Route> outputs, ModelMetrics metrics) {

        static ModelInfo from(TrainedModel model) {
            return new ModelInfo(model.version(), model.origin(), model.createdAt(),
                    FeatureEncoder.FEATURE_NAMES, List.of(Route.values()), model.metrics());
        }
    }
}
