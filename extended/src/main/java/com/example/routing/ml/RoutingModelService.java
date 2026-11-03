package com.example.routing.ml;

import com.example.routing.config.ModelProperties;
import com.example.routing.domain.Route;
import deepnetts.net.FeedForwardNetwork;
import deepnetts.util.FileIO;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

/**
 * Owns the lifecycle of the routing network: loads it from disk on startup (or trains a new
 * one), persists it, and hot-swaps it on retraining without interrupting in-flight requests.
 *
 * <p>Retraining, manual or scheduled, trains and evaluates a candidate first. The candidate replaces
 * the active model only if it passes the quality gate; otherwise the active model and its file stay unchanged.
 */
@Service
public class RoutingModelService {

    private static final Logger log = LoggerFactory.getLogger(RoutingModelService.class);

    private final ModelProperties properties;
    private final RoutingModelTrainer trainer;
    private final AtomicReference<TrainedModel> current = new AtomicReference<>();
    private volatile RetrainResult lastRetraining;

    public RoutingModelService(ModelProperties properties) {
        this.properties = properties;
        this.trainer = new RoutingModelTrainer(properties);
    }

    /**
     * Outcome of a training run. {@code active} is the model in use afterwards; {@code trainingSeed}
     * reproduces the candidate's training data.
     */
    public record RetrainResult(boolean activated, String reason, TrainedModel candidate, TrainedModel active,
                                long trainingSeed, Instant finishedAt) {
    }

    @PostConstruct
    void initialize() {
        if (!properties.retrainOnStartup()) {
            Optional<TrainedModel> loaded = loadFromDisk();
            if (loaded.isPresent()) {
                current.set(loaded.get());
                return;
            }
        }
        // the first model uses the configured seed, so a fresh installation is reproducible
        activateIfBetter(trainer.train(properties.seed()), properties.seed());
    }

    public Optional<TrainedModel> currentModel() {
        return Optional.ofNullable(current.get());
    }

    public Optional<RetrainResult> lastRetraining() {
        return Optional.ofNullable(lastRetraining);
    }

    /** Trains a candidate on fresh synthetic data and activates it if it passes the quality gate. */
    public synchronized RetrainResult retrain() {
        long seed = freshTrainingSeed(trainer.evaluationSeed(), ThreadLocalRandom.current()::nextLong);
        return activateIfBetter(trainer.train(seed), seed);
    }

    /**
     * A new random seed for each retraining, also after a restart. It is never the evaluation seed,
     * so fresh training data cannot duplicate the evaluation set.
     */
    static long freshTrainingSeed(long evaluationSeed, LongSupplier random) {
        long seed;
        do {
            seed = random.getAsLong();
        } while (seed == evaluationSeed);
        return seed;
    }

    /** Scheduled retraining; disabled unless {@code routing.model.retrain-cron} is set. */
    @Scheduled(cron = "${routing.model.retrain-cron:-}")
    void scheduledRetrain() {
        retrain();
    }

    /** Saves and activates the candidate if it passes the quality gate against the active model. */
    synchronized RetrainResult activateIfBetter(TrainedModel candidate, long trainingSeed) {
        TrainedModel active = current.get();
        RetrainResult result;
        if (active != null && !passesQualityGate(candidate.metrics(), active.metrics(), properties.qualityTolerance())) {
            result = new RetrainResult(false, String.format(Locale.ROOT,
                    "Candidate %s (training seed %d) rejected: net amount %.2f is more than %.1f %% below "
                            + "the active model %s with %.2f",
                    candidate.version(), trainingSeed, netAmount(candidate.metrics()),
                    properties.qualityTolerance() * 100, active.version(), netAmount(active.metrics())),
                    candidate, active, trainingSeed, Instant.now());
            log.warn(result.reason());
        } else {
            save(candidate);
            current.set(candidate);
            result = new RetrainResult(true, String.format(Locale.ROOT,
                    "Activated routing model %s (training seed %d, accuracy %.4f, net amount %.2f)",
                    candidate.version(), trainingSeed, candidate.metrics().accuracy(), netAmount(candidate.metrics())),
                    candidate, candidate, trainingSeed, Instant.now());
            log.info(result.reason());
        }
        lastRetraining = result;
        return result;
    }

    /** The candidate passes if its net amount is at most {@code tolerance} (a fraction) below the active model's. */
    static boolean passesQualityGate(ModelMetrics candidate, ModelMetrics active, double tolerance) {
        return netAmount(candidate) >= netAmount(active) - tolerance * Math.abs(netAmount(active));
    }

    private static double netAmount(ModelMetrics metrics) {
        return metrics.businessValue().model().netAmount();
    }

    private Optional<TrainedModel> loadFromDisk() {
        Path path = properties.path();
        if (!Files.exists(path)) {
            log.info("No routing model at {}, a new one will be trained", path.toAbsolutePath());
            return Optional.empty();
        }
        try {
            FeedForwardNetwork network = FileIO.createFromFile(path.toFile(), FeedForwardNetwork.class);
            int inputs = network.getInputLayer().getWidth();
            int outputs = network.getOutputLayer().getWidth();
            if (inputs != FeatureEncoder.FEATURE_COUNT || outputs != Route.values().length) {
                log.warn("Stored model has {} inputs / {} outputs but {} / {} are required; retraining",
                        inputs, outputs, FeatureEncoder.FEATURE_COUNT, Route.values().length);
                return Optional.empty();
            }
            if (network.getLabel() == null) {
                // saved by an older version of this application: derive a stable version from the file contents
                network.setLabel("routing-" + UUID.nameUUIDFromBytes(Files.readAllBytes(path)));
            }
            TrainedModel model = trainer.wrapLoaded(network, Files.getLastModifiedTime(path).toInstant());
            log.info("Loaded routing model {} from {}", model.version(), path.toAbsolutePath());
            return Optional.of(model);
        } catch (IOException | ClassNotFoundException | RuntimeException e) {
            log.warn("Could not load routing model from {}; retraining", path.toAbsolutePath(), e);
            return Optional.empty();
        }
    }

    private void save(TrainedModel model) {
        Path path = properties.path().toAbsolutePath();
        try {
            Files.createDirectories(path.getParent());
            // write to a temp file first so a crash never leaves a half-written model behind
            Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
            FileIO.writeToFile(model.network(), tmp.toString());
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            log.info("Saved routing model to {}", path);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not save routing model to " + path, e);
        }
    }
}
