package com.example.routing.ml;

import com.example.routing.domain.CardBrand;
import com.example.routing.domain.CardType;
import com.example.routing.domain.Channel;
import com.example.routing.domain.MerchantCategory;
import com.example.routing.domain.Transaction;
import deepnetts.tensor.Tensor1D;

import java.time.DayOfWeek;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Turns a {@link Transaction} into the input tensor of the routing network.
 * Every feature is scaled to roughly [-1, 1] so no explicit normalizer is needed,
 * and the same encoder is used for training and inference.
 */
public final class FeatureEncoder implements TensorEncoder<Transaction, Tensor1D> {

    /** Currencies with their own input; everything else falls into an "other" bucket. */
    static final List<String> MAJOR_CURRENCIES = List.of("USD", "EUR", "GBP");
    private static final double MAX_LOG_AMOUNT = Math.log1p(100_000);
    private static final int MAX_DECLINES = 5;

    public static final List<String> FEATURE_NAMES = featureNames();
    public static final int FEATURE_COUNT = FEATURE_NAMES.size();

    @Override
    public Tensor1D encodeToTensor(Transaction tx) {
        float[] features = new float[FEATURE_COUNT];
        int i = 0;

        // log scale: amounts span several orders of magnitude
        features[i++] = (float) Math.min(1.0, Math.log1p(tx.amount().doubleValue()) / MAX_LOG_AMOUNT);
        i = oneHot(features, i, tx.cardBrand().ordinal(), CardBrand.values().length);
        i = oneHot(features, i, tx.cardType().ordinal(), CardType.values().length);
        i = oneHot(features, i, tx.channel().ordinal(), Channel.values().length);
        i = oneHot(features, i, currencyBucket(tx.currency()), MAJOR_CURRENCIES.size() + 1);
        i = oneHot(features, i, tx.merchantCategory().ordinal(), MerchantCategory.values().length);
        features[i++] = flag(tx.crossBorder());
        features[i++] = flag(tx.threeDsAuthenticated());
        features[i++] = flag(tx.networkToken());

        // cyclical encoding so 23:00 and 00:00 are close together
        OffsetDateTime time = tx.timestampOrNow();
        double hourAngle = 2 * Math.PI * (time.getHour() + time.getMinute() / 60.0) / 24.0;
        features[i++] = (float) Math.sin(hourAngle);
        features[i++] = (float) Math.cos(hourAngle);
        DayOfWeek day = time.getDayOfWeek();
        features[i++] = flag(day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY);

        features[i++] = tx.customerRiskScore().floatValue();
        features[i++] = (float) Math.min(tx.recentDeclines(), MAX_DECLINES) / MAX_DECLINES;

        if (i != FEATURE_COUNT) {
            throw new IllegalStateException("Encoded " + i + " features, expected " + FEATURE_COUNT);
        }
        return Tensor1D.of(features);
    }

    private static List<String> featureNames() {
        List<String> names = new ArrayList<>();
        names.add("log_amount");
        for (CardBrand brand : CardBrand.values()) {
            names.add("brand_" + brand.name().toLowerCase());
        }
        for (CardType type : CardType.values()) {
            names.add("card_type_" + type.name().toLowerCase());
        }
        for (Channel channel : Channel.values()) {
            names.add("channel_" + channel.name().toLowerCase());
        }
        for (String currency : MAJOR_CURRENCIES) {
            names.add("currency_" + currency.toLowerCase());
        }
        names.add("currency_other");
        for (MerchantCategory category : MerchantCategory.values()) {
            names.add("mcc_" + category.name().toLowerCase());
        }
        names.addAll(List.of("cross_border", "three_ds", "network_token",
                "hour_sin", "hour_cos", "weekend", "customer_risk", "recent_declines"));
        return Collections.unmodifiableList(names);
    }

    private static int currencyBucket(String currency) {
        int idx = MAJOR_CURRENCIES.indexOf(currency);
        return idx >= 0 ? idx : MAJOR_CURRENCIES.size();
    }

    private static int oneHot(float[] features, int offset, int hot, int size) {
        features[offset + hot] = 1f;
        return offset + size;
    }

    private static float flag(boolean value) {
        return value ? 1f : 0f;
    }
}
