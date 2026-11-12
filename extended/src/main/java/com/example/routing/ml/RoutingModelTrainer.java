package com.example.routing.ml;

import com.example.routing.config.ModelProperties;
import com.example.routing.domain.Route;
import com.example.routing.domain.Transaction;
import com.example.routing.ml.ModelMetrics.BusinessValue;
import com.example.routing.ml.ModelMetrics.StrategyResult;
import com.example.routing.ml.TrainingDataGenerator.LabeledTransaction;
import deepnetts.core.DeepNetts;
import deepnetts.data.DataSetItem;
import deepnetts.data.TabularDataSet;
import deepnetts.net.FeedForwardNetwork;
import deepnetts.net.layers.activation.ActivationType;
import deepnetts.net.loss.LossType;
import deepnetts.net.train.BackpropagationTrainer;
import deepnetts.net.train.opt.OptimizerType;
import deepnetts.tensor.Tensor1D;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Builds, trains and evaluates the Deep Netts feed-forward network that scores routes.
 * Architecture: input layer (one neuron per feature), ReLU hidden layers and a softmax
 * output layer with one neuron per {@link Route}, trained with cross-entropy loss.
 *
 * <p>Every model is evaluated on the same fixed evaluation set, generated with {@link #evaluationSeed()}.
 * Training data never uses that seed: see {@link RoutingModelService#freshTrainingSeed}.
 */
public class RoutingModelTrainer {

    private static final Logger log = LoggerFactory.getLogger(RoutingModelTrainer.class);

    static {
        // the network is small, so one thread trains much faster than Deep Netts' default multithreading
        DeepNetts.getInstance().setMaxThreads(1);
    }

    private final ModelProperties properties;
    private final List<LabeledTransaction> evaluationSet;

    public RoutingModelTrainer(ModelProperties properties) {
        this.properties = properties;
        this.evaluationSet = new TrainingDataGenerator(evaluationSeed()).generate(properties.testSamples());
    }

    /** Seed of the fixed evaluation set. */
    long evaluationSeed() {
        return properties.seed() - 1;
    }

    /** Trains a new network on training data generated with {@code dataSeed} and evaluates it. */
    public TrainedModel train(long dataSeed) {
        List<LabeledTransaction> trainingData = new TrainingDataGenerator(dataSeed).generate(properties.trainingSamples());

        FeedForwardNetwork network = buildNetwork();
        BackpropagationTrainer trainer = network.getTrainer();
        trainer.setOptimizer(OptimizerType.ADAM)
                .setLearningRate(properties.learningRate())
                .setStopEpochs(properties.maxEpochs())
                .setStopError(properties.maxError())
                .setShuffle(true);
        // Deep Netts 4.0.5 updates the weights after every training example; its batch settings have no effect

        log.info("Training routing network on {} examples (data seed {}, {} features, hidden layers {})",
                trainingData.size(), dataSeed, FeatureEncoder.FEATURE_COUNT, properties.hiddenLayers());
        long start = System.nanoTime();
        network.train(toDataSet(trainingData));
        log.info("Training finished after {} epochs in {} ms, loss {}", trainer.getCurrentEpoch(),
                (System.nanoTime() - start) / 1_000_000, trainer.getTrainingLoss());

        ModelMetrics metrics = evaluate(network, evaluationSet, trainer.getTrainingLoss(), trainer.getCurrentEpoch());
        return new TrainedModel(network, metrics, Instant.now(), TrainedModel.Origin.TRAINED);
    }

    /** Wraps a network loaded from disk, evaluating it on the same evaluation set as trained models. */
    public TrainedModel wrapLoaded(FeedForwardNetwork network, Instant createdAt) {
        return new TrainedModel(network, evaluate(network, evaluationSet, null, null), createdAt, TrainedModel.Origin.LOADED);
    }

    List<LabeledTransaction> evaluationSet() {
        return evaluationSet;
    }

    private FeedForwardNetwork buildNetwork() {
        FeedForwardNetwork.Builder builder = FeedForwardNetwork.builder()
                .addInputLayer(FeatureEncoder.FEATURE_COUNT);
        for (int neurons : properties.hiddenLayers()) {
            builder.addFullyConnectedLayer(neurons, ActivationType.RELU);
        }
        FeedForwardNetwork network = builder
                .addOutputLayer(Route.values().length, ActivationType.SOFTMAX)
                .lossFunction(LossType.CROSS_ENTROPY)
                .randomSeed(properties.seed())
                .build();
        network.setOutputLabels(Arrays.stream(Route.values()).map(Route::name).toArray(String[]::new));
        // a random UUID as version: unique without any coordination, and saved with the model file
        network.setLabel("routing-" + UUID.randomUUID());
        return network;
    }

    static TabularDataSet<DataSetItem> toDataSet(List<LabeledTransaction> examples) {
        TabularDataSet<DataSetItem> dataSet =
                new TabularDataSet<>(FeatureEncoder.FEATURE_COUNT, Route.values().length);
        for (LabeledTransaction example : examples) {
            dataSet.add(new DataSetItem(
                    TrainedModel.ENCODER.encodeToTensor(example.transaction()),
                    Tensor1D.of(TrainedModel.oneHot(example.bestRoute()))));
        }
        String[] columns = new String[FeatureEncoder.FEATURE_COUNT + Route.values().length];
        FeatureEncoder.FEATURE_NAMES.toArray(columns);
        for (Route route : Route.values()) {
            columns[FeatureEncoder.FEATURE_COUNT + route.ordinal()] = route.name();
        }
        dataSet.setColumnNames(columns);
        return dataSet;
    }

    static ModelMetrics evaluate(FeedForwardNetwork network, List<LabeledTransaction> testData,
                                 Float trainingLoss, Integer epochs) {
        // like RoutingService: the model only chooses among routes that can process the transaction
        Function<Transaction, Route> modelChoice = tx -> {
            float[] scores = TrainedModel.predict(network, TrainedModel.ENCODER.encodeToTensor(tx));
            return bestEligible(tx, Comparator.comparingDouble(route -> scores[route.ordinal()]));
        };

        Map<Route, int[]> counts = new EnumMap<>(Route.class); // [correct, support]
        int correct = 0;
        for (LabeledTransaction example : testData) {
            Route predicted = modelChoice.apply(example.transaction());
            int[] routeCounts = counts.computeIfAbsent(example.bestRoute(), r -> new int[2]);
            routeCounts[1]++;
            if (predicted == example.bestRoute()) {
                routeCounts[0]++;
                correct++;
            }
        }
        Map<Route, ModelMetrics.RouteMetrics> perRoute = new EnumMap<>(Route.class);
        counts.forEach((route, c) -> perRoute.put(route, new ModelMetrics.RouteMetrics((double) c[0] / c[1], c[1])));
        double accuracy = testData.isEmpty() ? 0 : (double) correct / testData.size();

        StrategyResult fallback = measure(testData, example -> cheapestEligible(example.transaction()));
        StrategyResult model = measure(testData, example -> modelChoice.apply(example.transaction()));
        StrategyResult labels = measure(testData, LabeledTransaction::bestRoute);
        StrategyResult optimum = measure(testData, example -> revenueOptimum(example.transaction()));
        double gap = optimum.netAmount() - fallback.netAmount();
        BusinessValue businessValue = new BusinessValue(fallback, model, labels, optimum,
                gap > 0 ? (model.netAmount() - fallback.netAmount()) / gap : 0);

        log.info(String.format(Locale.ROOT, """
                        Routing network evaluation on %,d fixed evaluation transactions (simulation results):
                          accuracy %.4f
                          Strategy              Approval   Net amount   Fees paid
                          Fee-based fallback    %6.2f %%  %,12.2f  %,10.2f
                          Deep Netts model      %6.2f %%  %,12.2f  %,10.2f
                          Training labels       %6.2f %%  %,12.2f  %,10.2f
                          Revenue optimum       %6.2f %%  %,12.2f  %,10.2f
                          Model closes %.1f %% of the net amount gap between fallback and revenue optimum.""",
                testData.size(), accuracy,
                fallback.approvalRate() * 100, fallback.netAmount(), fallback.feesPaid(),
                model.approvalRate() * 100, model.netAmount(), model.feesPaid(),
                labels.approvalRate() * 100, labels.netAmount(), labels.feesPaid(),
                optimum.approvalRate() * 100, optimum.netAmount(), optimum.feesPaid(),
                businessValue.modelGainCaptured() * 100));
        return new ModelMetrics(accuracy, testData.size(), perRoute, trainingLoss, epochs, businessValue);
    }

    /** Expected amount kept: the amount minus the fee, received only if the transaction is approved. */
    static double expectedNetAmount(Route route, Transaction tx) {
        double approval = TrainingDataGenerator.approvalRate(route, tx);
        return approval * (tx.amount().doubleValue() - route.estimatedFee(tx.amount()).doubleValue());
    }

    /** Same rule as the service's fee-based fallback: the eligible route with the lowest fee. */
    static Route cheapestEligible(Transaction tx) {
        return bestEligible(tx, Comparator.comparing((Route route) -> route.estimatedFee(tx.amount())).reversed());
    }

    static Route revenueOptimum(Transaction tx) {
        return bestEligible(tx, Comparator.comparingDouble(route -> expectedNetAmount(route, tx)));
    }

    /** The eligible route that ranks highest by {@code order}; on a tie the first in declaration order. */
    private static Route bestEligible(Transaction tx, Comparator<Route> order) {
        return Arrays.stream(Route.values()).filter(route -> route.supports(tx)).max(order).orElseThrow();
    }

    /** Expected totals of a routing strategy on the evaluation set. */
    private static StrategyResult measure(List<LabeledTransaction> testData,
                                          Function<LabeledTransaction, Route> strategy) {
        double approvals = 0;
        double approvedAmount = 0;
        double feesPaid = 0;
        for (LabeledTransaction example : testData) {
            Transaction tx = example.transaction();
            Route route = strategy.apply(example);
            double approval = TrainingDataGenerator.approvalRate(route, tx);
            approvals += approval;
            approvedAmount += approval * tx.amount().doubleValue();
            feesPaid += approval * route.estimatedFee(tx.amount()).doubleValue();
        }
        int n = Math.max(1, testData.size());
        return new StrategyResult(approvals / n, approvedAmount, feesPaid, approvedAmount - feesPaid);
    }
}
