package com.example.routing.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.nio.file.Path;
import java.util.List;

/**
 * Settings for training and persisting the routing network.
 *
 * @param path              where the trained Deep Netts network is stored
 * @param retrainOnStartup  train a fresh model on startup even if {@code path} exists
 * @param trainingSamples   number of examples used for training
 * @param testSamples       number of held-out examples used for evaluation
 * @param hiddenLayers      neurons per hidden (ReLU) layer
 * @param maxEpochs         training stops after this many epochs
 * @param maxError          training stops once the loss drops below this value
 * @param learningRate      optimizer learning rate
 * @param batchSize         mini-batch size; 0 updates weights after every example (online training)
 * @param seed             random seed for data generation and weight initialisation
 * @param retrainCron       cron expression for scheduled retraining; "-" disables it
 * @param qualityTolerance  a retrained model is activated only if its net amount on the evaluation set is at
 *                          most this fraction below the active model's (0.01 = 1 %)
 */
@Validated
@ConfigurationProperties("routing.model")
public record ModelProperties(
        @DefaultValue("models/routing-model.dnet") Path path,
        @DefaultValue("false") boolean retrainOnStartup,
        @DefaultValue("20000") @Positive int trainingSamples,
        @DefaultValue("4000") @Positive int testSamples,
        @DefaultValue({"32", "16"}) @NotEmpty List<@Positive Integer> hiddenLayers,
        @DefaultValue("20") @Positive int maxEpochs,
        @DefaultValue("0.05") @Positive float maxError,
        @DefaultValue("0.001") @Positive float learningRate,
        @DefaultValue("64") @PositiveOrZero int batchSize,
        @DefaultValue("42") long seed,
        @DefaultValue("-") String retrainCron,
        @DefaultValue("0.01") @DecimalMin("0.0") @DecimalMax("1.0") double qualityTolerance) {
}
