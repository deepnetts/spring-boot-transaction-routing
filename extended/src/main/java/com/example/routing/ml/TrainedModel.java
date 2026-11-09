package com.example.routing.ml;

import com.example.routing.domain.Route;
import com.example.routing.domain.Transaction;
import deepnetts.net.FeedForwardNetwork;
import deepnetts.tensor.Tensor1D;

import java.time.Instant;

/**
 * A Deep Netts network together with its evaluation metrics.
 * Deep Netts networks keep activations in the layers, so inference is serialised per instance.
 */
public final class TrainedModel {

    public enum Origin { TRAINED, LOADED }

    /** Turns a transaction into the network's input tensor; shared by training and inference. */
    static final TensorEncoder<Transaction, Tensor1D> ENCODER = new FeatureEncoder();

    private final FeedForwardNetwork network;
    private final ModelMetrics metrics;
    private final Instant createdAt;
    private final Origin origin;

    TrainedModel(FeedForwardNetwork network, ModelMetrics metrics, Instant createdAt, Origin origin) {
        this.network = network;
        this.metrics = metrics;
        this.createdAt = createdAt;
        this.origin = origin;
    }

    /** Returns one score per {@link Route}, indexed by ordinal; scores sum to 1. */
    public float[] predict(Transaction tx) {
        Tensor1D input = ENCODER.toTensor(tx);
        synchronized (network) {
            return predict(network, input);
        }
    }

    /**
     * Runs the network on one input tensor. Uses {@code predict(Tensor)} because in Deep Netts 4.0.4
     * {@code FeedForwardNetwork.predict(float[])} fails on a network loaded from a file. Deep Netts returns
     * the same output array on every call, so the scores are copied.
     */
    static float[] predict(FeedForwardNetwork network, Tensor1D input) {
        return network.predict(input).getValues().clone();
    }

    /** Unique version, stored in the network's label so that it is saved and loaded with the model file. */
    public String version() {
        return network.getLabel();
    }

    public FeedForwardNetwork network() {
        return network;
    }

    public ModelMetrics metrics() {
        return metrics;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Origin origin() {
        return origin;
    }

    static int argMax(float[] values) {
        int best = 0;
        for (int i = 1; i < values.length; i++) {
            if (values[i] > values[best]) {
                best = i;
            }
        }
        return best;
    }

    static float[] oneHot(Route route) {
        float[] target = new float[Route.values().length];
        target[route.ordinal()] = 1f;
        return target;
    }
}
