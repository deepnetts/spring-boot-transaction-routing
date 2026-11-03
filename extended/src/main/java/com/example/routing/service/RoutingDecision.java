package com.example.routing.service;

import com.example.routing.domain.Route;

import java.math.BigDecimal;
import java.util.List;

/**
 * Where to send a transaction.
 *
 * @param transactionId echo of the request's transaction id
 * @param route         primary route to send the authorization to
 * @param confidence    model score of the primary route among eligible routes (0-1)
 * @param source        whether the neural network or the rule-based fallback decided
 * @param modelVersion  version of the model used, or {@code null} for the rule-based fallback
 * @param candidates    all eligible routes ranked best first; retry down this list on soft declines
 * @param excluded      routes that cannot process this transaction, with the reason
 */
public record RoutingDecision(
        String transactionId,
        Route route,
        double confidence,
        DecisionSource source,
        String modelVersion,
        List<Candidate> candidates,
        List<ExcludedRoute> excluded) {

    public enum DecisionSource { MODEL, RULES_FALLBACK }

    public record Candidate(Route route, double score, BigDecimal estimatedFee) {
    }

    public record ExcludedRoute(Route route, String reason) {
    }
}
