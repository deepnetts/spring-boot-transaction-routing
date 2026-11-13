package com.example.routing.minimal.ml;

import com.example.routing.minimal.domain.Payment;
import deepnetts.tensor.Tensor1D;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PaymentEncoderTest {

    private final PaymentEncoder encoder = new PaymentEncoder();

    @Test
    void encodesEveryFieldInTheOrderOfTheFeatureNames() {
        Tensor1D tensor = encoder.encodeToTensor(new Payment(120, true, true, false, 0.05));

        assertThat(tensor.getValues()).hasSize(PaymentEncoder.FEATURE_NAMES.size());
        assertThat(tensor.get(0)).isCloseTo((float) (Math.log1p(120) / Math.log1p(10_000)), within(1e-6f));
        assertThat(tensor.get(1)).isEqualTo(1f); // cross_border
        assertThat(tensor.get(2)).isEqualTo(1f); // online
        assertThat(tensor.get(3)).isEqualTo(0f); // debit_card
        assertThat(tensor.get(4)).isEqualTo(0.05f); // risk_score
    }

    @Test
    void largeAmountsAreCappedAtOne() {
        assertThat(encoder.encodeToTensor(new Payment(50_000, false, false, true, 0)).get(0)).isEqualTo(1f);
    }
}
