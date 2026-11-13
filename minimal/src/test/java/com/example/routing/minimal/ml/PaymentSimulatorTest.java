package com.example.routing.minimal.ml;

import com.example.routing.minimal.domain.Payment;
import com.example.routing.minimal.domain.Processor;
import com.example.routing.minimal.ml.PaymentSimulator.LabeledPayment;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentSimulatorTest {

    static final Payment SAFE_DOMESTIC_DEBIT = new Payment(80, false, false, true, 0.05);
    static final Payment FOREIGN_CARD_ONLINE = new Payment(120, true, true, false, 0.05);
    static final Payment RISKY_ONLINE = new Payment(60, false, true, false, 0.70);

    @Test
    void labelsFollowTheBusinessLogic() {
        assertThat(PaymentSimulator.bestProcessor(SAFE_DOMESTIC_DEBIT)).isEqualTo(Processor.LOCAL_BANK);
        assertThat(PaymentSimulator.bestProcessor(FOREIGN_CARD_ONLINE)).isEqualTo(Processor.GLOBAL_PROCESSOR);
        assertThat(PaymentSimulator.bestProcessor(RISKY_ONLINE)).isEqualTo(Processor.RISK_SPECIALIST);
    }

    @Test
    void cheapestBaselineAlwaysPicksTheLocalBank() {
        assertThat(Processor.cheapest(SAFE_DOMESTIC_DEBIT)).isEqualTo(Processor.LOCAL_BANK);
        assertThat(Processor.cheapest(FOREIGN_CARD_ONLINE)).isEqualTo(Processor.LOCAL_BANK);
        assertThat(Processor.cheapest(RISKY_ONLINE)).isEqualTo(Processor.LOCAL_BANK);
    }

    @Test
    void simpleRuleBaselineFollowsItsRule() {
        assertThat(Processor.simpleRule(SAFE_DOMESTIC_DEBIT)).isEqualTo(Processor.LOCAL_BANK);
        assertThat(Processor.simpleRule(FOREIGN_CARD_ONLINE)).isEqualTo(Processor.GLOBAL_PROCESSOR);
        assertThat(Processor.simpleRule(RISKY_ONLINE)).isEqualTo(Processor.RISK_SPECIALIST);
    }

    @Test
    void everyProcessorIsBestForAMeaningfulShareOfPayments() {
        List<LabeledPayment> payments = new PaymentSimulator(RoutingModel.TRAINING_SEED).generate(RoutingModel.TRAINING_PAYMENTS);
        Map<Processor, Long> counts = payments.stream()
                .collect(Collectors.groupingBy(LabeledPayment::bestProcessor, Collectors.counting()));
        for (Processor processor : Processor.values()) {
            assertThat(counts.getOrDefault(processor, 0L)).as(processor.name()).isGreaterThan(payments.size() / 10);
        }
    }

    @Test
    void sameSeedGivesSameDataAndTestDataIsSeparateFromTrainingData() {
        Function<Long, List<Payment>> generate = seed -> new PaymentSimulator(seed).generate(1_000).stream()
                .map(LabeledPayment::payment).toList();
        assertThat(generate.apply(RoutingModel.TRAINING_SEED)).isEqualTo(generate.apply(RoutingModel.TRAINING_SEED));

        Set<Payment> training = new HashSet<>(generate.apply(RoutingModel.TRAINING_SEED));
        assertThat(generate.apply(RoutingModel.TEST_SEED)).noneMatch(training::contains);
    }
}
