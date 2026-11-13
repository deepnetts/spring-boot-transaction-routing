package com.example.routing.minimal.ml;

import deepnetts.tensor.TensorBase;

/**
 * Turns a business record into the tensor that a Deep Netts network reads.
 *
 * <p>Training and prediction use the same encoder, so the network always receives its inputs
 * in the same order and on the same scale.
 *
 * @param <R> the business record, for example a payment
 * @param <T> the Deep Netts tensor type that the network reads
 */
@FunctionalInterface
public interface TensorEncoder<R, T extends TensorBase> {

    T encodeToTensor(R record);
}
