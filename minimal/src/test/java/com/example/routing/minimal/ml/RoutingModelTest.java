package com.example.routing.minimal.ml;

import com.example.routing.minimal.domain.Processor;
import com.example.routing.minimal.ml.PaymentSimulator.LabeledPayment;
import deepnetts.net.FeedForwardNetwork;
import deepnetts.tensor.Tensor1D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RoutingModelTest {

    static FeedForwardNetwork network;
    static List<LabeledPayment> testSet;

    @BeforeAll
    static void trainModel() {
        network = RoutingModel.train(new PaymentSimulator(RoutingModel.TRAINING_SEED).generate(RoutingModel.TRAINING_PAYMENTS));
        testSet = new PaymentSimulator(RoutingModel.TEST_SEED).generate(RoutingModel.TEST_PAYMENTS);
    }

    @Test
    void modelBeatsTheBaselineOnUnseenPayments() {
        RoutingModel.Evaluation evaluation = RoutingModel.evaluate(network, testSet);

        double model = evaluation.model().merchantKeeps();
        assertThat(evaluation.model().bestChoiceRate()).isGreaterThan(0.90);
        assertThat(model).isGreaterThan(evaluation.cheapest().merchantKeeps());
        assertThat(model).isGreaterThan(evaluation.simpleRule().merchantKeeps());
        assertThat(model).isLessThanOrEqualTo(evaluation.bestPossible().merchantKeeps());
        assertThat(evaluation.gainCaptured(evaluation.model())).isGreaterThan(0.80);
    }

    @Test
    void reportedAmountsMatchTheRevenueFormula() {
        RoutingModel.Evaluation evaluation = RoutingModel.evaluate(network, testSet);

        double expected = testSet.stream()
                .mapToDouble(example -> PaymentSimulator.expectedRevenue(Processor.cheapest(example.payment()), example.payment()))
                .sum();
        assertThat(evaluation.cheapest().merchantKeeps()).isCloseTo(expected, within(0.01));
        assertThat(evaluation.bestPossible().bestChoiceRate()).isEqualTo(1.0);
    }

    @Test
    void savedModelGivesTheSamePredictionsAfterLoading(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("routing-model.dnet");
        RoutingModel.save(network, file);
        FeedForwardNetwork loaded = RoutingModel.load(file);

        assertThat(Files.size(file)).isPositive();
        for (LabeledPayment example : testSet) {
            Tensor1D input = RoutingModel.ENCODER.encodeToTensor(example.payment());
            assertThat(RoutingModel.predict(loaded, input)).containsExactly(RoutingModel.predict(network, input));
        }
    }
}
