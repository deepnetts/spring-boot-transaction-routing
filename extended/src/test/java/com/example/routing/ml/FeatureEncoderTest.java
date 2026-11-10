package com.example.routing.ml;

import com.example.routing.domain.CardBrand;
import com.example.routing.domain.Transaction;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FeatureEncoderTest {

    private final FeatureEncoder encoder = new FeatureEncoder();

    @Test
    void encodesEveryFeatureInARangeTheNetworkCanUse() {
        assertThat(FeatureEncoder.FEATURE_NAMES).hasSize(FeatureEncoder.FEATURE_COUNT).doesNotHaveDuplicates();

        for (TrainingDataGenerator.LabeledTransaction example : new TrainingDataGenerator(7).generate(500)) {
            float[] features = encoder.encodeToTensor(example.transaction()).getValues();
            assertThat(features).hasSize(FeatureEncoder.FEATURE_COUNT);
            for (float value : features) {
                assertThat(value).isBetween(-1f, 1f);
            }
        }
    }

    @Test
    void oneHotEncodesTheCardBrand() {
        Transaction tx = new TrainingDataGenerator(7).generate(1).getFirst().transaction();
        float[] features = encoder.encodeToTensor(tx).getValues();

        int offset = FeatureEncoder.FEATURE_NAMES.indexOf("brand_visa");
        float sum = 0;
        for (int i = 0; i < CardBrand.values().length; i++) {
            sum += features[offset + i];
        }
        assertThat(sum).isEqualTo(1f);
        assertThat(features[offset + tx.cardBrand().ordinal()]).isEqualTo(1f);
    }
}
