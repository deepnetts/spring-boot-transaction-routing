package com.example.routing.ml;

import com.example.routing.domain.Route;

import java.util.Map;

/**
 * Evaluation of the routing network on the fixed evaluation set. All numbers are simulation results.
 *
 * @param accuracy      share of evaluation transactions routed to their labelled route
 * @param testSamples   number of evaluation transactions
 * @param perRoute      recall and support for each route that occurs in the evaluation set
 * @param trainingLoss  final training loss, or {@code null} for a model loaded from disk
 * @param epochs        epochs trained, or {@code null} for a model loaded from disk
 * @param businessValue expected business result of the model compared with other strategies
 */
public record ModelMetrics(
        double accuracy,
        int testSamples,
        Map<Route, RouteMetrics> perRoute,
        Float trainingLoss,
        Integer epochs,
        BusinessValue businessValue) {

    /**
     * @param recall  share of transactions whose best route is this one that the model picked correctly
     * @param support number of test transactions whose best route is this one
     */
    public record RouteMetrics(double recall, int support) {
    }

    /**
     * Expected results of four routing strategies on the same evaluation transactions, computed with the
     * simulator's approval rates and the routes' fees. Every strategy only uses eligible routes.
     *
     * @param feeBasedFallback  cheapest eligible route, as used by the service when no model is loaded
     * @param model             eligible route with the highest model score, as used by the service
     * @param labelStrategy     the synthetic training labels: approval rate - 2 x fee rate, plus noise
     * @param revenueOptimum    eligible route with the highest expected net amount; an upper bound that is
     *                          only computable because the simulator knows its own approval rates
     * @param modelGainCaptured share of the net amount gap between fee-based fallback and revenue optimum
     *                          that the model closes
     */
    public record BusinessValue(
            StrategyResult feeBasedFallback,
            StrategyResult model,
            StrategyResult labelStrategy,
            StrategyResult revenueOptimum,
            double modelGainCaptured) {
    }

    /**
     * Expected totals over the evaluation set. Amounts are summed in their transaction currencies without
     * conversion, so they are synthetic amount units, not money in one currency.
     *
     * @param approvalRate   average simulated approval rate of the chosen routes
     * @param approvedAmount sum of approval rate x amount
     * @param feesPaid       sum of approval rate x fee; a fee is only paid when the transaction is approved
     * @param netAmount      approvedAmount - feesPaid
     */
    public record StrategyResult(double approvalRate, double approvedAmount, double feesPaid, double netAmount) {
    }
}
