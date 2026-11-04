package com.example.routing.minimal;

import com.example.routing.minimal.PaymentSimulator.LabeledPayment;
import deepnetts.core.DeepNetts;
import deepnetts.data.DataSetItem;
import deepnetts.data.TabularDataSet;
import deepnetts.net.FeedForwardNetwork;
import deepnetts.net.layers.activation.ActivationType;
import deepnetts.net.loss.LossType;
import deepnetts.net.train.opt.OptimizerType;
import deepnetts.tensor.Tensor1D;
import deepnetts.util.FileIO;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * The complete machine learning workflow, one method per step:
 * {@link #toFeatures} → {@link #train} → {@link #evaluate} → {@link #save} / {@link #load} → {@link #recommend}.
 *
 * <p>On startup the saved network is loaded, or a new one is trained and saved if there is none.
 * Either way it is then evaluated on payments it has never seen.
 */
@Component
public class RoutingModel {

    private static final Logger log = LoggerFactory.getLogger(RoutingModel.class);

    static final int TRAINING_PAYMENTS = 5_000;
    static final int TEST_PAYMENTS = 1_000;
    // different seeds, so the test payments are not the training payments
    static final long TRAINING_SEED = 1;
    static final long TEST_SEED = 2;

    private static final Processor[] PROCESSORS = Processor.values();
    private static final int FEATURE_COUNT = 5;
    private static final double MAX_LOG_AMOUNT = Math.log1p(10_000);

    static {
        // the network is tiny, so one thread trains much faster than coordinating several
        DeepNetts.getInstance().setMaxThreads(1);
    }

    private final Path modelFile;
    private FeedForwardNetwork network;

    public RoutingModel(@Value("${routing.model-file}") Path modelFile) {
        this.modelFile = modelFile;
    }

    @PostConstruct
    void start() throws IOException, ClassNotFoundException {
        if (Files.exists(modelFile)) {
            network = load(modelFile);
            log.info("Loaded routing model from {}", modelFile.toAbsolutePath());
        } else {
            network = train(new PaymentSimulator(TRAINING_SEED).generate(TRAINING_PAYMENTS));
            save(network, modelFile);
            log.info("Saved routing model to {}", modelFile.toAbsolutePath());
        }
        log.info(evaluate(network, new PaymentSimulator(TEST_SEED).generate(TEST_PAYMENTS)).toTable());
    }

    // ---- Step 1: preprocessing - turn a payment into the numbers the network reads ----

    /** Five inputs, each scaled to the range 0..1. */
    static float[] toFeatures(PaymentRequest payment) {
        return new float[]{
                // log scale, because amounts range from 1 EUR to thousands
                (float) Math.min(1.0, Math.log1p(payment.amount()) / MAX_LOG_AMOUNT),
                payment.crossBorder() ? 1f : 0f,
                payment.online() ? 1f : 0f,
                payment.debitCard() ? 1f : 0f,
                (float) payment.riskScore()};
    }

    // ---- Step 2: training ----

    /** Trains a network with 5 inputs, one hidden layer and one output per processor. */
    static FeedForwardNetwork train(List<LabeledPayment> trainingSet) {
        TabularDataSet<DataSetItem> dataSet = new TabularDataSet<>(FEATURE_COUNT, PROCESSORS.length);
        for (LabeledPayment example : trainingSet) {
            float[] target = new float[PROCESSORS.length];
            target[example.bestProcessor().ordinal()] = 1f; // one-hot: 1 for the best processor
            dataSet.add(new DataSetItem(toFeatures(example.payment()), target));
        }
        // required: Deep Netts uses the output column names as class labels and fails without them
        dataSet.setColumnNames(new String[]{"amount", "cross_border", "online", "debit_card", "risk_score",
                Processor.LOCAL_BANK.name(), Processor.GLOBAL_PROCESSOR.name(), Processor.RISK_SPECIALIST.name()});

        FeedForwardNetwork network = FeedForwardNetwork.builder()
                .addInputLayer(FEATURE_COUNT)
                .addFullyConnectedLayer(16, ActivationType.RELU)
                .addOutputLayer(PROCESSORS.length, ActivationType.SOFTMAX)
                .lossFunction(LossType.CROSS_ENTROPY)
                .randomSeed(42)
                .build();
        // Deep Netts 4.0.4 updates the weights after every training example; its batch settings have no effect
        network.getTrainer()
                .setOptimizer(OptimizerType.ADAM)
                .setLearningRate(0.001f)
                .setMaxEpochs(100);

        log.info("Training routing model on {} payments", trainingSet.size());
        long start = System.nanoTime();
        network.train(dataSet);
        log.info("Training finished in {} ms", (System.nanoTime() - start) / 1_000_000);
        return network;
    }

    // ---- Step 3: evaluation on held-out payments, compared with the non-ML baseline ----

    /** Runs all four strategies on the same test payments, with the same fees and approval rules. */
    static Evaluation evaluate(FeedForwardNetwork network, List<LabeledPayment> testSet) {
        return new Evaluation(
                testSet.size(),
                measure(testSet, Processor::cheapest),
                measure(testSet, Processor::simpleRule),
                measure(testSet, payment -> bestScore(predict(network, toFeatures(payment)))),
                measure(testSet, PaymentSimulator::bestProcessor));
    }

    /**
     * Business result of a routing strategy, measured with the simulator's hidden approval probabilities.
     * A payment is approved with probability {@code approval}; only then is the amount received and the fee paid.
     */
    private static Evaluation.Result measure(List<LabeledPayment> testSet, Function<PaymentRequest, Processor> strategy) {
        int bestChoices = 0;
        double approvals = 0;
        double approvedSales = 0;
        double feesPaid = 0;
        for (LabeledPayment example : testSet) {
            PaymentRequest payment = example.payment();
            Processor processor = strategy.apply(payment);
            double approval = PaymentSimulator.approvalProbability(processor, payment);
            if (processor == example.bestProcessor()) {
                bestChoices++;
            }
            approvals += approval;
            approvedSales += approval * payment.amount();
            feesPaid += approval * processor.fee(payment);
        }
        // approvedSales - feesPaid is the sum of PaymentSimulator.expectedRevenue over the test payments
        return new Evaluation.Result((double) bestChoices / testSet.size(), approvals / testSet.size(),
                approvedSales, feesPaid, approvedSales - feesPaid);
    }

    // ---- Step 4: saving and loading ----

    static void save(FeedForwardNetwork network, Path file) throws IOException {
        Path absolute = file.toAbsolutePath();
        Files.createDirectories(absolute.getParent());
        FileIO.writeToFile(network, absolute.toString());
    }

    static FeedForwardNetwork load(Path file) throws IOException, ClassNotFoundException {
        return FileIO.createFromFile(file.toFile(), FeedForwardNetwork.class);
    }

    // ---- Step 5: inference - used by the REST endpoint ----

    public RoutingRecommendation recommend(PaymentRequest payment) {
        float[] scores = scores(payment);
        Map<Processor, Double> modelScores = new EnumMap<>(Processor.class);
        for (Processor processor : PROCESSORS) {
            modelScores.put(processor, Math.round(scores[processor.ordinal()] * 10_000) / 10_000.0);
        }
        return new RoutingRecommendation(bestScore(scores), modelScores, Processor.cheapest(payment));
    }

    /** A Deep Netts network keeps intermediate results in its layers, so one prediction at a time. */
    private synchronized float[] scores(PaymentRequest payment) {
        return predict(network, toFeatures(payment));
    }

    /** Runs the network. Returns one softmax score per processor; the scores sum to 1. */
    static float[] predict(FeedForwardNetwork network, float[] features) {
        // predict(Tensor) also works on a network loaded from a file; predict(float[]) does not in Deep Netts 4.0.4
        return network.predict(Tensor1D.of(features)).getValues().clone();
    }

    private static Processor bestScore(float[] scores) {
        int best = 0;
        for (int i = 1; i < scores.length; i++) {
            if (scores[i] > scores[best]) {
                best = i;
            }
        }
        return PROCESSORS[best];
    }

    /**
     * Evaluation on held-out payments. All results are simulation results.
     *
     * @param payments     number of test payments
     * @param cheapest     always the cheapest processor (no machine learning)
     * @param simpleRule   hand-written rule of thumb (no machine learning)
     * @param model        the processor with the highest model score
     * @param bestPossible always the best processor (only possible because the simulator knows the hidden rules)
     */
    public record Evaluation(int payments, Result cheapest, Result simpleRule, Result model, Result bestPossible) {

        /**
         * Expected results over all test payments, computed with the simulator's approval probabilities.
         *
         * @param bestChoiceRate share of payments sent to the best processor (for the model: its accuracy)
         * @param approvalRate   average approval probability of the chosen processors
         * @param approvedSales  expected EUR of approved payments
         * @param feesPaid       expected EUR of fees; a fee is only paid when the payment is approved
         * @param merchantKeeps  approvedSales - feesPaid
         */
        public record Result(double bestChoiceRate, double approvalRate, double approvedSales,
                             double feesPaid, double merchantKeeps) {
        }

        /** Share of the extra money the best possible routing earns over the cheapest processor. */
        public double gainCaptured(Result result) {
            return (result.merchantKeeps() - cheapest.merchantKeeps())
                    / (bestPossible.merchantKeeps() - cheapest.merchantKeeps());
        }

        String toTable() {
            StringBuilder table = new StringBuilder(String.format(Locale.ROOT, """
                    Evaluation on %,d test payments that were never used for training (simulation results):
                      Strategy              Best choice  Approval  Approved sales  Fees paid  Merchant keeps  Gain captured
                    """, payments));
            row(table, "Cheapest processor", cheapest);
            row(table, "Simple rule", simpleRule);
            row(table, "Deep Netts model", model);
            row(table, "Best possible", bestPossible);
            table.append("""
                      Amounts in EUR, expected values: fees are only paid on approved payments.
                      Merchant keeps = approved sales - fees paid. Gain captured = share of the extra money
                      the best possible routing earns over the cheapest processor.""");
            return table.toString();
        }

        private void row(StringBuilder table, String strategy, Result result) {
            table.append(String.format(Locale.ROOT, "  %-20s %10.1f %% %7.2f %% %,15.2f %,10.2f %,15.2f %12.1f %%%n",
                    strategy, result.bestChoiceRate() * 100, result.approvalRate() * 100, result.approvedSales(),
                    result.feesPaid(), result.merchantKeeps(), gainCaptured(result) * 100));
        }
    }
}
