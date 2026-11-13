package com.example.routing.minimal.domain;

import java.util.Map;

/**
 * The answer of the routing endpoint.
 *
 * @param processor         processor with the highest model score
 * @param modelScores       neural network output per processor (softmax, sums to 1). These are scores for
 *                          "which processor is best", NOT approval probabilities of the processors.
 * @param baselineProcessor what the non-ML baseline (always the cheapest processor) would choose
 */
public record RoutingRecommendation(
        Processor processor,
        Map<Processor, Double> modelScores,
        Processor baselineProcessor) {
}
