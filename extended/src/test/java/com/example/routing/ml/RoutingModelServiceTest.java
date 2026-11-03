package com.example.routing.ml;

import com.example.routing.TestModelProperties;
import com.example.routing.config.ModelProperties;
import com.example.routing.ml.ModelMetrics.BusinessValue;
import com.example.routing.ml.ModelMetrics.StrategyResult;
import com.example.routing.ml.TrainingDataGenerator.LabeledTransaction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RoutingModelServiceTest {

    @TempDir
    Path dir;

    @Test
    void savedModelIsReusedWithoutRetrainingAndGivesIdenticalPredictions() throws Exception {
        Path file = dir.resolve("routing-model.dnet");
        ModelProperties properties = TestModelProperties.small(file);

        RoutingModelService first = new RoutingModelService(properties);
        first.initialize();
        TrainedModel trained = first.currentModel().orElseThrow();
        byte[] savedBytes = Files.readAllBytes(file);

        RoutingModelService second = new RoutingModelService(properties);
        second.initialize();
        TrainedModel loaded = second.currentModel().orElseThrow();

        assertThat(trained.origin()).isEqualTo(TrainedModel.Origin.TRAINED);
        assertThat(loaded.origin()).isEqualTo(TrainedModel.Origin.LOADED);
        assertThat(loaded.version()).isEqualTo(trained.version());
        assertThat(Files.readAllBytes(file)).isEqualTo(savedBytes);
        assertThat(loaded.metrics().accuracy()).isEqualTo(trained.metrics().accuracy());
        for (LabeledTransaction example : new TrainingDataGenerator(7).generate(200)) {
            assertThat(loaded.predict(example.transaction())).containsExactly(trained.predict(example.transaction()));
        }
    }

    @Test
    void weakCandidateIsRejectedAndTheActiveModelAndFileAreKept() throws Exception {
        Path file = dir.resolve("routing-model.dnet");
        RoutingModelService service = new RoutingModelService(TestModelProperties.small(file));
        service.initialize();
        TrainedModel active = service.currentModel().orElseThrow();
        byte[] savedBytes = Files.readAllBytes(file);

        // a candidate trained on very little data for one epoch
        String activeVersion = active.version();
        TrainedModel weak = new RoutingModelTrainer(TestModelProperties.withTraining(file, 200, 1)).train(43);
        RoutingModelService.RetrainResult result = service.activateIfBetter(weak, 43);

        assertThat(result.activated()).isFalse();
        assertThat(result.reason()).contains("rejected", weak.version(), activeVersion, "training seed 43");
        assertThat(weak.version()).isNotEqualTo(activeVersion);
        assertThat(service.currentModel()).containsSame(active);
        assertThat(service.currentModel().orElseThrow().version()).isEqualTo(activeVersion);
        assertThat(Files.readAllBytes(file)).isEqualTo(savedBytes);
        assertThat(service.lastRetraining()).contains(result);
    }

    @Test
    void retrainingAfterARestartTrainsOnDifferentData() {
        ModelProperties properties = TestModelProperties.small(dir.resolve("routing-model.dnet"));
        RoutingModelService beforeRestart = new RoutingModelService(properties);
        beforeRestart.initialize();
        RoutingModelService.RetrainResult first = beforeRestart.retrain();

        RoutingModelService afterRestart = new RoutingModelService(properties);
        afterRestart.initialize();
        RoutingModelService.RetrainResult second = afterRestart.retrain();

        assertThat(afterRestart.currentModel().orElseThrow().origin())
                .isIn(TrainedModel.Origin.LOADED, TrainedModel.Origin.TRAINED);
        assertThat(second.trainingSeed()).isNotEqualTo(first.trainingSeed());
        assertThat(second.candidate().version()).isNotEqualTo(first.candidate().version());
        var probe = new TrainingDataGenerator(7).generate(1).getFirst().transaction();
        assertThat(second.candidate().predict(probe)).isNotEqualTo(first.candidate().predict(probe));
    }

    @Test
    void freshTrainingSeedIsNeverTheEvaluationSeed() {
        var values = java.util.List.of(41L, 41L, 7L).iterator();

        assertThat(RoutingModelService.freshTrainingSeed(41, values::next)).isEqualTo(7);
    }

    @Test
    void qualityGateAllowsAtMostTheToleratedDrop() {
        assertThat(RoutingModelService.passesQualityGate(metrics(995), metrics(1000), 0.01)).isTrue();
        assertThat(RoutingModelService.passesQualityGate(metrics(1010), metrics(1000), 0.01)).isTrue();
        assertThat(RoutingModelService.passesQualityGate(metrics(980), metrics(1000), 0.01)).isFalse();
    }

    private static ModelMetrics metrics(double modelNetAmount) {
        StrategyResult other = new StrategyResult(0.8, 0, 0, 0);
        StrategyResult model = new StrategyResult(0.8, modelNetAmount, 0, modelNetAmount);
        return new ModelMetrics(0.9, 1, Map.of(), null, null, new BusinessValue(other, model, other, other, 1));
    }
}
