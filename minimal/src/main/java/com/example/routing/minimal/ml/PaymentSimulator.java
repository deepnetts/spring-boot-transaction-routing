package com.example.routing.minimal.ml;

import com.example.routing.minimal.domain.Payment;
import com.example.routing.minimal.domain.Processor;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Stands in for the merchant's historical payment data, which this example does not have.
 *
 * <p>It generates random payments and labels each one with the processor that would have earned the
 * merchant the most money. To decide that, it uses hidden, synthetic approval probabilities
 * ({@link #approvalProbability}). The neural network never sees these rules: it only sees the five
 * payment inputs and the resulting label, exactly as it would only see past outcomes in real life.
 */
public class PaymentSimulator {

    private final Random random;

    public PaymentSimulator(long seed) {
        this.random = new Random(seed);
    }

    /** A payment together with the processor that would have been best for it (the training label). */
    public record LabeledPayment(Payment payment, Processor bestProcessor) {
    }

    public List<LabeledPayment> generate(int count) {
        List<LabeledPayment> payments = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Payment payment = randomPayment();
            payments.add(new LabeledPayment(payment, bestProcessor(payment)));
        }
        return payments;
    }

    private Payment randomPayment() {
        // most payments are small (median about 45 EUR), a few are large
        double amount = Math.clamp(Math.exp(3.8 + 1.4 * random.nextGaussian()), 1.0, 10_000.0);
        return new Payment(
                Math.round(amount * 100) / 100.0,
                random.nextDouble() < 0.25,
                random.nextDouble() < 0.60,
                random.nextDouble() < 0.40,
                Math.pow(random.nextDouble(), 2.5)); // mostly safe payments, some risky ones
    }

    /**
     * Hidden rule: synthetic probability that the processor approves the payment.
     * Used only to create labels and to measure business value, never as a model input.
     */
    static double approvalProbability(Processor processor, Payment payment) {
        double approval = switch (processor) {
            case LOCAL_BANK -> 0.96
                    - (payment.crossBorder() ? 0.25 : 0)
                    - (payment.online() ? 0.04 : 0)
                    - (payment.amount() > 500 ? 0.10 : 0)
                    - 0.45 * payment.riskScore();
            case GLOBAL_PROCESSOR -> 0.93
                    - (payment.crossBorder() ? 0.03 : 0)
                    - (payment.online() ? 0.02 : 0)
                    - 0.35 * payment.riskScore();
            case RISK_SPECIALIST -> 0.82
                    - 0.08 * payment.riskScore();
        };
        return Math.clamp(approval, 0.0, 1.0);
    }

    /** Money the merchant expects to keep: the payment is only received (minus the fee) if it is approved. */
    static double expectedRevenue(Processor processor, Payment payment) {
        return approvalProbability(processor, payment) * (payment.amount() - processor.fee(payment));
    }

    /** The label: the processor with the highest expected revenue for this payment. */
    static Processor bestProcessor(Payment payment) {
        Processor best = Processor.values()[0];
        for (Processor processor : Processor.values()) {
            if (expectedRevenue(processor, payment) > expectedRevenue(best, payment)) {
                best = processor;
            }
        }
        return best;
    }
}
