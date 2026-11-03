package com.example.routing.service;

import com.example.routing.TestModelProperties;
import com.example.routing.domain.CardBrand;
import com.example.routing.domain.CardType;
import com.example.routing.domain.Channel;
import com.example.routing.domain.Route;
import com.example.routing.domain.Transaction;
import com.example.routing.ml.RoutingModelService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Routing rules without a model: eligibility, availability and the fee-based fallback. */
class RoutingServiceTest {

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final RouteHealthRegistry health = new RouteHealthRegistry();
    // not initialized, so no model is loaded and the service uses the fee-based fallback
    private final RoutingService service = new RoutingService(
            new RoutingModelService(TestModelProperties.small(Path.of("unused.dnet"))), health, meters);

    @Test
    void withoutAModelEligibleRoutesAreRankedByFee() {
        RoutingDecision decision = service.route(visaCredit(new BigDecimal("100.00")));

        assertThat(decision.source()).isEqualTo(RoutingDecision.DecisionSource.RULES_FALLBACK);
        assertThat(decision.route()).isEqualTo(Route.DOMESTIC_ACQUIRER);
        assertThat(decision.candidates()).extracting(RoutingDecision.Candidate::route)
                .containsExactly(Route.DOMESTIC_ACQUIRER, Route.GLOBAL_ACQUIRER, Route.HIGH_RISK_ACQUIRER);
        assertThat(decision.excluded()).extracting(RoutingDecision.ExcludedRoute::route)
                .containsExactlyInAnyOrder(Route.AMEX_DIRECT, Route.DEBIT_NETWORK);
        assertThat(meters.counter("routing.decisions", "route", "DOMESTIC_ACQUIRER", "source", "RULES_FALLBACK").count())
                .isEqualTo(1);
    }

    @Test
    void unavailableRouteIsExcluded() {
        health.setAvailable(Route.DOMESTIC_ACQUIRER, false);

        RoutingDecision decision = service.route(visaCredit(new BigDecimal("100.00")));

        assertThat(decision.route()).isEqualTo(Route.GLOBAL_ACQUIRER);
        assertThat(decision.excluded()).contains(new RoutingDecision.ExcludedRoute(Route.DOMESTIC_ACQUIRER, "route unavailable"));
    }

    @Test
    void transactionNoRouteCanProcessIsRejected() {
        Transaction amexAboveAllLimits = new Transaction("t-3", new BigDecimal("150000.00"), "USD", CardBrand.AMEX,
                CardType.CREDIT, "US", "US", "5411", Channel.ECOMMERCE, true, false, 0.1, 0, null);

        assertThatThrownBy(() -> service.route(amexAboveAllLimits)).isInstanceOf(NoEligibleRouteException.class);
    }

    private static Transaction visaCredit(BigDecimal amount) {
        return new Transaction("t-1", amount, "USD", CardBrand.VISA, CardType.CREDIT, "US", "US", "5411",
                Channel.ECOMMERCE, true, false, 0.1, 0, null);
    }
}
