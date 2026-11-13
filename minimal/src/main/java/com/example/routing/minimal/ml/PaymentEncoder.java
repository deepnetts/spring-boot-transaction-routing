package com.example.routing.minimal.ml;

import com.example.routing.minimal.domain.Payment;
import deepnetts.tensor.Tensor1D;

import java.util.List;

/** Encodes a payment as the five inputs of the routing network, each scaled to the range 0..1. */
public class PaymentEncoder implements TensorEncoder<Payment, Tensor1D> {

    /** Input names in tensor order; also the input column names of the training data. */
    public static final List<String> FEATURE_NAMES =
            List.of("amount", "cross_border", "online", "debit_card", "risk_score");

    private static final double MAX_LOG_AMOUNT = Math.log1p(10_000);

    @Override
    public Tensor1D encodeToTensor(Payment payment) {
        return new Tensor1D(
                // log scale, because amounts range from 1 EUR to thousands
                (float) Math.min(1.0, Math.log1p(payment.amount()) / MAX_LOG_AMOUNT),
                payment.crossBorder() ? 1f : 0f,
                payment.online() ? 1f : 0f,
                payment.debitCard() ? 1f : 0f,
                (float) payment.riskScore());
    }
}
