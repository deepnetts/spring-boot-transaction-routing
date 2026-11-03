package com.example.routing;

import com.example.routing.config.ModelProperties;

import java.nio.file.Path;
import java.util.List;

/** Small training settings so tests run in seconds instead of minutes. */
public final class TestModelProperties {

    public static final int TRAINING_SAMPLES = 3_000;
    public static final int TEST_SAMPLES = 1_000;
    public static final int MAX_EPOCHS = 10;

    private TestModelProperties() {
    }

    public static ModelProperties small(Path modelFile) {
        return withTraining(modelFile, TRAINING_SAMPLES, MAX_EPOCHS);
    }

    public static ModelProperties withTraining(Path modelFile, int trainingSamples, int maxEpochs) {
        return new ModelProperties(modelFile, false, trainingSamples, TEST_SAMPLES, List.of(32, 16),
                maxEpochs, 0.05f, 0.001f, 64, 42, "-", 0.01);
    }
}
