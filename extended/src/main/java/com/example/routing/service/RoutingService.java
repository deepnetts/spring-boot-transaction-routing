package com.example.routing.service;

import com.example.routing.domain.Route;
import com.example.routing.domain.Transaction;
import com.example.routing.ml.RoutingModelService;
import com.example.routing.ml.TrainedModel;
import com.example.routing.service.RoutingDecision.Candidate;
import com.example.routing.service.RoutingDecision.DecisionSource;
import com.example.routing.service.RoutingDecision.ExcludedRoute;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Routes a transaction in two stages:
 * <ol>
 *   <li>hard rules remove routes that cannot process it (brand, currency, limits) or are down;</li>
 *   <li>the neural network ranks the remaining routes by learned approval/cost trade-off.</li>
 * </ol>
 * If no model is available, eligible routes are ranked by estimated fee instead.
 */
@Service
public class RoutingService {

    private final RoutingModelService modelService;
    private final RouteHealthRegistry healthRegistry;
    private final MeterRegistry meterRegistry;

    public RoutingService(RoutingModelService modelService, RouteHealthRegistry healthRegistry,
                          MeterRegistry meterRegistry) {
        this.modelService = modelService;
        this.healthRegistry = healthRegistry;
        this.meterRegistry = meterRegistry;
    }

    public RoutingDecision route(Transaction tx) {
        List<Route> eligible = new ArrayList<>();
        List<ExcludedRoute> excluded = new ArrayList<>();
        for (Route route : Route.values()) {
            Optional<String> reason = route.ineligibilityReason(tx)
                    .or(() -> healthRegistry.isAvailable(route) ? Optional.empty() : Optional.of("route unavailable"));
            reason.ifPresentOrElse(r -> excluded.add(new ExcludedRoute(route, r)), () -> eligible.add(route));
        }
        if (eligible.isEmpty()) {
            throw new NoEligibleRouteException(excluded);
        }

        Optional<TrainedModel> model = modelService.currentModel();
        List<Candidate> candidates = model
                .map(m -> rankByModel(m, tx, eligible))
                .orElseGet(() -> rankByFee(tx, eligible));
        Candidate best = candidates.get(0);
        DecisionSource source = model.isPresent() ? DecisionSource.MODEL : DecisionSource.RULES_FALLBACK;
        meterRegistry.counter("routing.decisions", "route", best.route().name(), "source", source.name()).increment();
        return new RoutingDecision(
                tx.transactionId(),
                best.route(),
                best.score(),
                source,
                model.map(TrainedModel::version).orElse(null),
                candidates,
                excluded);
    }

    private List<Candidate> rankByModel(TrainedModel model, Transaction tx, List<Route> eligible) {
        float[] scores = model.predict(tx);
        // renormalise the softmax output over eligible routes only
        double total = eligible.stream().mapToDouble(r -> scores[r.ordinal()]).sum();
        return eligible.stream()
                .sorted(Comparator.comparingDouble((Route r) -> scores[r.ordinal()]).reversed()
                        .thenComparing(r -> r.estimatedFee(tx.amount())))
                .map(route -> new Candidate(route,
                        total > 0 ? round(scores[route.ordinal()] / total) : round(1.0 / eligible.size()),
                        route.estimatedFee(tx.amount())))
                .toList();
    }

    private List<Candidate> rankByFee(Transaction tx, List<Route> eligible) {
        return eligible.stream()
                .map(route -> new Candidate(route, round(1.0 / eligible.size()), route.estimatedFee(tx.amount())))
                .sorted(Comparator.comparing(Candidate::estimatedFee))
                .toList();
    }

    private static double round(double value) {
        return Math.round(value * 10_000) / 10_000.0;
    }
}
