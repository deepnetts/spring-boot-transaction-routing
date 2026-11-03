package com.example.routing.minimal;

import java.util.Arrays;
import java.util.Comparator;

/**
 * The three payment processors a payment can be sent to, with their contractual fees.
 * Fees are known in advance, so they are plain Java. How often each processor approves
 * a payment is NOT known in advance; that is what the neural network learns from examples.
 * The declaration order is the order of the network's output neurons.
 */
public enum Processor {
    /** Cheap, good for safe domestic payments. */
    LOCAL_BANK(0.010, 0.003, 0.10),
    /** More expensive, good for cards issued abroad. */
    GLOBAL_PROCESSOR(0.025, 0.025, 0.25),
    /** Most expensive, approves risky payments that others decline. */
    RISK_SPECIALIST(0.035, 0.035, 0.30);

    private final double creditCardRate;
    private final double debitCardRate;
    private final double fixedFee;

    Processor(double creditCardRate, double debitCardRate, double fixedFee) {
        this.creditCardRate = creditCardRate;
        this.debitCardRate = debitCardRate;
        this.fixedFee = fixedFee;
    }

    /** Fee in EUR the processor charges for this payment. */
    public double fee(PaymentRequest payment) {
        double rate = payment.debitCard() ? debitCardRate : creditCardRate;
        return payment.amount() * rate + fixedFee;
    }

    /** The non-ML baseline: always send the payment to the processor with the lowest fee. */
    public static Processor cheapest(PaymentRequest payment) {
        return Arrays.stream(values())
                .min(Comparator.comparingDouble(processor -> processor.fee(payment)))
                .orElseThrow();
    }

    /**
     * A second, stronger non-ML baseline: a hand-written rule of thumb. Its risk threshold was picked
     * by trying a few values on simulated payments, so it benefits from knowing the simulator.
     */
    public static Processor simpleRule(PaymentRequest payment) {
        if (payment.riskScore() > 0.25) {
            return RISK_SPECIALIST;
        }
        return payment.crossBorder() ? GLOBAL_PROCESSOR : LOCAL_BANK;
    }
}
