package com.example.routing.ml;

import com.example.routing.TestModelProperties;
import com.example.routing.ml.ModelMetrics.BusinessValue;
import com.example.routing.ml.TrainingDataGenerator.LabeledTransaction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RoutingModelTrainerTest {

    static RoutingModelTrainer trainer;
    static TrainedModel model;

    @BeforeAll
    static void train() {
        trainer = new RoutingModelTrainer(TestModelProperties.small(Path.of("unused.dnet")));
        model = trainer.train(42);
    }

    @Test
    void labelsAreAlwaysEligibleRoutes() {
        for (LabeledTransaction example : new TrainingDataGenerator(42).generate(5_000)) {
            assertThat(example.bestRoute().supports(example.transaction())).isTrue();
        }
    }

    @Test
    void evaluationSetIsSeparateFromTrainingData() {
        Set<String> evaluation = encoded(trainer.evaluationSet());
        // the first training run uses the configured seed (42); retrainings use random seeds
        LongStream.of(42, 43, 1_234_567, -98_765).forEach(seed -> assertThat(encoded(new TrainingDataGenerator(seed)
                .generate(TestModelProperties.TRAINING_SAMPLES))).doesNotContainAnyElementsOf(evaluation));
    }

    @Test
    void everyTrainedModelGetsAUniqueVersion() {
        RoutingModelTrainer tiny = new RoutingModelTrainer(TestModelProperties.withTraining(Path.of("unused.dnet"), 200, 1));
        // several models within the same second, which collided with timestamp-based versions
        Set<String> versions = LongStream.range(0, 5).mapToObj(seed -> tiny.train(seed).version())
                .collect(Collectors.toSet());

        assertThat(versions).hasSize(5).allMatch(version -> version.startsWith("routing-"));
    }

    @Test
    void modelBeatsTheFeeBasedFallbackAndStaysBelowTheRevenueOptimum() {
        BusinessValue value = model.metrics().businessValue();
        double optimum = value.revenueOptimum().netAmount();

        assertThat(model.metrics().accuracy()).isGreaterThan(0.85);
        assertThat(value.model().netAmount()).isGreaterThan(value.feeBasedFallback().netAmount());
        assertThat(value.model().netAmount()).isLessThanOrEqualTo(optimum);
        assertThat(value.labelStrategy().netAmount()).isLessThanOrEqualTo(optimum);
        assertThat(value.modelGainCaptured()).isBetween(0.5, 1.0);
    }

    @Test
    void netAmountIsApprovedAmountMinusFeesPaid() {
        ModelMetrics.StrategyResult fallback = model.metrics().businessValue().feeBasedFallback();
        double expected = trainer.evaluationSet().stream()
                .mapToDouble(example -> RoutingModelTrainer.expectedNetAmount(
                        RoutingModelTrainer.cheapestEligible(example.transaction()), example.transaction()))
                .sum();

        assertThat(fallback.netAmount()).isCloseTo(fallback.approvedAmount() - fallback.feesPaid(),
                within(1e-6));
        assertThat(fallback.netAmount()).isCloseTo(expected, within(0.01));
    }

    private static Set<String> encoded(List<LabeledTransaction> examples) {
        return examples.stream()
                .map(example -> Arrays.toString(TrainedModel.ENCODER.encodeToTensor(example.transaction()).getValues()))
                .collect(Collectors.toSet());
    }
}
